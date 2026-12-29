package com.homecare.config.agreement;

import com.homecare.common.api.ApiResponse;
import com.homecare.auth.RoleCode;
import com.homecare.contract.SettlementRecordDto;
import com.homecare.contract.SettlementRecordDto.SettlementStatus;
import com.homecare.contract.SettlementRecordDto.SettlementType;
import com.homecare.contract.UserSummaryDto;
import com.homecare.contract.visit.SettlementQueryProvider;
import com.homecare.entity.agreement.M4PeriodSettlementEntity;
import com.homecare.mapper.agreement.SettlementMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * M4 Spring 装配：注册 CONTRACT_PERIOD 轨道的统一结算查询提供方（与 M2 的 ONCE_ORDER 并存，
 * 按当前登录身份先过滤再交给聚合方分页）。其余组件（合同外观、服务、控制器、维护任务）由组件扫描装配。
 */
@Configuration
public class M4Configuration {

    @Bean
    public SettlementQueryProvider m4SettlementQuery(SettlementMapper settlements) {
        return new SettlementQueryProvider() {
            @Override
            public SettlementType type() {
                return SettlementType.CONTRACT_PERIOD;
            }

            @Override
            public List<SettlementRecordDto> visibleTo(UserSummaryDto principal) {
                String filterUser = principal == null || principal.role() == RoleCode.ADMIN
                        ? null : principal.userId();
                return settlements.selectVisible(filterUser).stream().map(M4Configuration::toRecord).toList();
            }
        };
    }

    private static SettlementRecordDto toRecord(M4PeriodSettlementEntity row) {
        OffsetDateTime createdAt = row.createdAt == null
                ? OffsetDateTime.now(ApiResponse.BUSINESS_OFFSET) : row.createdAt;
        return new SettlementRecordDto(
                row.settlementId,
                SettlementType.CONTRACT_PERIOD,
                row.contractId,
                row.elderId,
                row.workerId,
                row.periodLabel,
                row.amount,
                SettlementStatus.valueOf(row.status),
                createdAt);
    }
}
