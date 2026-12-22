package com.homecare.m2.config;

import com.homecare.core.contract.M1PlatformFacade;
import com.homecare.core.contract.SettlementRecordDto;
import com.homecare.core.contract.UserSummaryDto;
import com.homecare.core.contract.visit.FulfillmentFacade;
import com.homecare.core.contract.visit.ReservationFacade;
import com.homecare.core.contract.visit.SettlementQueryProvider;
import com.homecare.core.contract.visit.WorkOrderFacade;
import com.homecare.m2.service.*;
import com.homecare.m2.store.JdbcM2Store;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * M2 Spring 装配：把已验证的领域内核（纯 Java 类）组装为容器 Bean，并注入 PostgreSQL 仓储。
 *
 * <p>设计取舍：领域 service 保持无注解的纯构造方式，既有 T01~T11 可直接 new 出来回归
 * （默认内存仓储）；本配置负责把 {@link JdbcM2Store} 注入三个领域服务，使 Spring 运行时
 * 的全部读写落到 m2_* 表。M3 工单和履约接口由真实模块提供。</p>
 */
@Configuration
public class M2Configuration {

    @Bean
    public TimeResourceService timeResourceService(JdbcM2Store store) {
        return new TimeResourceService(store);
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

    @Bean
    public DispatchService dispatchService(M1PlatformFacade platform, CandidateRanker ranker,
                                           QuoteService quote, TimeResourceService timeResource,
                                           WorkOrderFacade workOrder, JdbcM2Store store) {
        return new DispatchService(platform, ranker, quote, timeResource, workOrder,
                store::saveAssignment, key -> {}, store);
    }

    @Bean
    public OnceBillingService onceBillingService(FulfillmentFacade fulfillment, JdbcM2Store store) {
        return new OnceBillingService(fulfillment, store);
    }

    /** M3 通过持久化的指派及预约快照反查真实来源。 */
    @Bean
    public ReservationFacade m2ReservationFacade(JdbcM2Store store) {
        return store::assignment;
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
