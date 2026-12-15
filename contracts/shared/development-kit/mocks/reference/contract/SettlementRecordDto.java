package com.homecare.core.contract;


import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record SettlementRecordDto(
        String settlementId, SettlementType settlementType, String refId, String elderId, String workerId,
        String periodLabel, BigDecimal amount, SettlementStatus status, OffsetDateTime createdAt) {
    public SettlementRecordDto {
        createdAt = createdAt.withOffsetSameInstant(java.time.ZoneOffset.ofHours(8));
    }

    public enum SettlementType { ONCE_ORDER, CONTRACT_PERIOD }
    public enum SettlementStatus { PENDING, RECORDED, ADJUSTED }
}
