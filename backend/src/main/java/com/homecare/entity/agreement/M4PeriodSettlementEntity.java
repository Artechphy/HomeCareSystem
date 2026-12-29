package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 按自然月记录固定薪资与履约差异（m4_period_settlement）。 */
@TableName("m4_period_settlement")
public class M4PeriodSettlementEntity {
    @TableId(value = "settlement_id", type = IdType.INPUT)
    public String settlementId;
    public String contractId;
    public String elderId;
    public String workerId;
    public String periodLabel;
    public BigDecimal amount;
    public String status;
    public OffsetDateTime createdAt;
    public BigDecimal baseAmount;
    public LocalDate periodStart;
    public LocalDate periodEnd;
    public String differences;
}
