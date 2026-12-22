package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

/** m2_assignment：每次指派独立留痕，退单不覆盖。UNIQUE(reservation_id, worker_id)。 */
@TableName("m2_assignment")
public class AssignmentEntity {
    @TableId(value = "assignment_id", type = IdType.INPUT)
    public String assignmentId;
    public String reservationId;
    public String workerId;
    public BigDecimal score;
    /** 选择或处理依据（R/F/L/load 等可解释字段） */
    public String reason;
    /** ACTIVE / RETURNED / CANCELLED / FINISHED */
    public String status;
    public String orderId;
    public OffsetDateTime createdAt;
    public OffsetDateTime endedAt;
    public String endReason;
}
