package com.homecare.core.contract;

import com.homecare.core.api.ApiResponse;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record SettlementRecordDto(
        String settlementId, SettlementType settlementType, String refId, String elderId, String workerId,
        String periodLabel, BigDecimal amount, SettlementStatus status, OffsetDateTime createdAt) {
    public SettlementRecordDto {
        createdAt = createdAt.withOffsetSameInstant(ApiResponse.BUSINESS_OFFSET);
    }

    public enum SettlementType { ONCE_ORDER, CONTRACT_PERIOD }
    public enum SettlementStatus { PENDING, RECORDED, ADJUSTED }
}
