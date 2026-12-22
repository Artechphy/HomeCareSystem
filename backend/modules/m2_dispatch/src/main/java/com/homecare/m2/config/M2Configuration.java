package com.homecare.m2.config;

import com.homecare.core.contract.M1PlatformFacade;
import com.homecare.core.contract.SettlementRecordDto;
import com.homecare.core.contract.UserSummaryDto;
import com.homecare.core.contract.visit.FulfillmentFacade;
import com.homecare.core.contract.visit.ReservationFacade;
import com.homecare.core.contract.visit.SettlementQueryProvider;
import com.homecare.core.contract.visit.TimeResourceFacade;
import com.homecare.core.contract.visit.WorkOrderFacade;
import com.homecare.core.contract.visit.VisitTypes.Key;
import com.homecare.m2.service.*;
import com.homecare.m2.stub.*;
import com.homecare.m2.store.JdbcM2Store;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Optional;

/**
 * M2 Spring 装配：把已验证的领域内核（纯 Java 类）组装为容器 Bean，并注入 PostgreSQL 仓储。
 *
 * <p>设计取舍：领域 service 保持无注解的纯构造方式，既有 T01~T11 可直接 new 出来回归
 * （默认内存仓储）；本配置负责把 {@link JdbcM2Store} 注入三个领域服务，使 Spring 运行时
 * 的全部读写落到 m2_* 表。M3 相关 Facade 仍用 @ConditionalOnMissingBean 内存替身。</p>
 */
@Configuration
public class M2Configuration {

    /** 兼容进程内 M3 工单替身与结算扫描任务的过渡状态（不再是查询数据源）。 */
    @Bean
    public M2MemoryState m2MemoryState() {
        return new M2MemoryState();
    }

    /** 时间资源服务：M2 是双方时间占用的唯一写手，实现 TimeResourceFacade 供 M4 复用。 */
    @Bean
    public TimeResourceService timeResourceService(JdbcM2Store store) {
        return new TimeResourceService(store);
    }

    @Bean
    @ConditionalOnMissingBean(TimeResourceFacade.class)
    public TimeResourceFacade m2TimeResourceBridge(TimeResourceService service) {
        return service;
    }

    /** M3 未提供工单 Facade 时的内存替身；M3 接入后自动让位。 */
    @Bean
    @ConditionalOnMissingBean(WorkOrderFacade.class)
    public WorkOrderFacade m2WorkOrderFacade(M2MemoryState state, JdbcM2Store store) {
        return new InMemoryWorkOrderFacade(state, (int) store.maxOrderSequence());
    }

    /** M3 未提供履约 Facade 时的内存替身；M3 接入后自动让位。 */
    @Bean
    @ConditionalOnMissingBean(FulfillmentFacade.class)
    public FulfillmentFacade m2FulfillmentFacade(M2MemoryState state) {
        return new InMemoryFulfillmentFacade(state);
    }

    @Bean
    public QuoteService quoteService(M1PlatformFacade platform) {
        return new QuoteService(platform);
    }

    @Bean
    public CandidateRanker candidateRanker(M1PlatformFacade platform, FulfillmentFacade fulfillment,
                                           TimeResourceService timeResource) {
        return new CandidateRanker(platform, fulfillment, timeResource);
    }

    /** 派单编排：assignmentSink 写 DB 指派留痕并登记内存来源；releaseSink 清内存工作态。 */
    @Bean
    public DispatchService dispatchService(M1PlatformFacade platform, CandidateRanker ranker,
                                           QuoteService quote, TimeResourceService timeResource,
                                           WorkOrderFacade workOrder, M2MemoryState state,
                                           JdbcM2Store store) {
        return new DispatchService(platform, ranker, quote, timeResource, workOrder,
                visit -> {
                    store.saveAssignment(visit);
                    if (workOrder instanceof InMemoryWorkOrderFacade stub) {
                        stub.seedSource(visit);
                    }
                    state.assignments.put(visit.key().visitId(), visit);
                },
                key -> releaseWorkingState(state, key),
                store);
    }

    private static void releaseWorkingState(M2MemoryState state, Key key) {
        state.orders.remove(key);
        String assignmentId = key.visitId();
        state.assignments.remove(assignmentId);
        state.orderToAssignment.entrySet().removeIf(e -> assignmentId.equals(e.getValue()));
    }

    @Bean
    public OnceBillingService onceBillingService(FulfillmentFacade fulfillment, JdbcM2Store store) {
        return new OnceBillingService(fulfillment, store);
    }

    /** ReservationFacade：M3 回查指派来源（visitId 即 assignmentId）。 */
    @Bean
    @ConditionalOnMissingBean(ReservationFacade.class)
    public ReservationFacade m2ReservationFacade(M2MemoryState state) {
        return assignmentId -> Optional.ofNullable(state.assignments.get(assignmentId));
    }

    /** 统一结算查询提供方：按当前登录身份过滤按次结算记录（数据来自 m2_once_settlement）。 */
    @Bean
    public SettlementQueryProvider m2SettlementQuery(OnceBillingService billing, M1PlatformFacade platform) {
        return new SettlementQueryProvider() {
            @Override
            public SettlementRecordDto.SettlementType type() {
                return SettlementRecordDto.SettlementType.ONCE_ORDER;
            }

            @Override
            public List<SettlementRecordDto> visibleTo(UserSummaryDto principal) {
                return billing.listAll().stream()
                        .map(OnceBillingService.OnceSettlement::toDto)
                        .filter(r -> switch (principal.role()) {
                            case ADMIN -> true;
                            case WORKER -> principal.userId().equals(r.workerId());
                            case ELDER -> principal.userId().equals(r.elderId());
                        })
                        .toList();
            }
        };
    }
}
