package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/** m2_reservation：临时预约及提交防重。UNIQUE(elder_id, request_id)。 */
@TableName("m2_reservation")
public class ReservationEntity {
    @TableId(value = "reservation_id", type = IdType.INPUT)
    public String reservationId;
    public String elderId;
    public String requestId;
    /** PENDING_MATCH / MATCHED / NO_CANDIDATE / CANCELLED / FINISHED */
    public String status;
    public String note;
    public OffsetDateTime createdAt;
    public LocalDate serviceDate;
    public LocalTime startTime;
    public LocalTime endTime;
}
