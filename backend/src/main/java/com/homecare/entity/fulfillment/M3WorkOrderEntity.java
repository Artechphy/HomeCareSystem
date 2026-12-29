package com.homecare.entity.fulfillment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/** 统一工单及来源快照（m3_work_order）。 */
@TableName("m3_work_order")
public class M3WorkOrderEntity {
    @TableId(value = "order_id", type = IdType.INPUT)
    public String orderId;
    public String sourceType;
    public String sourceId;
    public String visitId;
    public String planId;
    public String idempotencyKey;
    public String payloadHash;
    public String status;
    public String codeDigest;
    public OffsetDateTime codeExpiresAt;
    public Integer failedAttempts;
    public OffsetDateTime createdAt;
    public String elderId;
    public String workerId;
    public LocalDate serviceDate;
    public LocalTime startTime;
    public LocalTime endTime;
}