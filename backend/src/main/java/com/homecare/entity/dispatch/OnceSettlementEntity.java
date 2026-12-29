package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** m2_once_settlement：按次结算，仅临时履约。CHECK：ADJUSTED 需审阅人与依据。 */
@TableName("m2_once_settlement")
public class OnceSettlementEntity {
    @TableId(value = "settlement_id", type = IdType.INPUT)
    public String settlementId;
    public String orderId;
    public String assignmentId;
    public String elderId;
    public String workerId;
    public String periodLabel;
    public BigDecimal amount;
    /** PENDING / RECORDED / ADJUSTED */
    public String status;
    public OffsetDateTime createdAt;
    public String reviewerId;
    public String reviewNote;
    public OffsetDateTime reviewedAt;
    /** 原报价，复核改额时保留 */
    public BigDecimal quotedAmount;
}
