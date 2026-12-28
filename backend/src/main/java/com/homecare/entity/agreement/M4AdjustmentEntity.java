package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** 薪资复核台账，确认原额也留痕（m4_adjustment）。 */
@TableName("m4_adjustment")
public class M4AdjustmentEntity {
    @TableId(value = "adjustment_id", type = IdType.INPUT)
    public String adjustmentId;
    public String settlementId;
    public String reviewerId;
    public String reason;
    public OffsetDateTime createdAt;
    public BigDecimal oldAmount;
    public BigDecimal newAmount;
}
