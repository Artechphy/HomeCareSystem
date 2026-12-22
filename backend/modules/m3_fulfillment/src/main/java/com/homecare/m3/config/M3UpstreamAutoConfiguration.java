package com.homecare.m3.config;

import com.homecare.core.contract.visit.ContractFacade;
import com.homecare.core.contract.visit.ReservationFacade;
import com.homecare.core.contract.visit.TimeResourceFacade;
import com.homecare.core.contract.visit.VisitTypes.Conflict;
import com.homecare.core.contract.visit.VisitTypes.ContractSummary;
import com.homecare.core.contract.visit.VisitTypes.Key;
import com.homecare.core.contract.visit.VisitTypes.Visit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

import java.util.List;
import java.util.Optional;

/**
 * 上游 M2/M4 未接入时的 fail-closed 兜底（仅在真实 Bean 缺失时注册，真实实现存在时自动让位）。
 * 兜底不伪造成功：来源查无数据、时间锁不持有，建单校验以 13005 拒绝；查询类接口与种子工单仍可演示。
 */
@AutoConfiguration
public class M3UpstreamAutoConfiguration {
    private static final Logger log = LoggerFactory.getLogger(M3UpstreamAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean(ReservationFacade.class)
    public ReservationFacade m3FailClosedReservationFacade() {
        log.warn("M3 fallback: ReservationFacade 未接入（M2 未装配），建单来源校验将按 13005 拒绝直到 M2 提供真实 Bean。");
        return assignmentId -> Optional.<Visit>empty();
    }

    @Bean
    @ConditionalOnMissingBean(ContractFacade.class)
    public ContractFacade m3FailClosedContractFacade() {
        log.warn("M3 fallback: ContractFacade 未接入（M4 未装配），建单来源校验将按 13005 拒绝直到 M4 提供真实 Bean。");
        return new ContractFacade() {
            @Override
            public Optional<Visit> occurrence(String visitId) {
                return Optional.empty();
            }

            @Override
            public Optional<ContractSummary> contract(String contractId) {
                return Optional.empty();
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(TimeResourceFacade.class)
    public TimeResourceFacade m3FailClosedTimeResourceFacade() {
        log.warn("M3 fallback: TimeResourceFacade 未接入（M2 未装配），时间锁检查一律视为不通过（fail-closed）。");
        return new TimeResourceFacade() {
            @Override
            public List<Conflict> check(List<Visit> visits) {
                return visits.stream()
                        .map(visit -> new Conflict(visit.key(), visit.window().serviceDate(), "时间资源模块未接入"))
                        .toList();
            }

            @Override
            public void lockAll(List<Visit> visits) {
                throw new IllegalStateException("TimeResourceFacade 未接入，禁止加锁");
            }

            @Override
            public void release(Key key) {
                // 未接入时无可释放资源
            }

            @Override
            public boolean holds(Visit visit) {
                return false;
            }
        };
    }
}