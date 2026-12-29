package com.homecare.entity.fulfillment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/** 工单状态审计，仅追加（m3_transition）。 */
@TableName("m3_transition")
public class M3TransitionEntity {
    @TableId(value = "event_id", type = IdType.INPUT)
    public String eventId;
    public String orderId;
    public String fromStatus;
    public String toStatus;
    public String actorId;
    public String reason;
    public OffsetDateTime createdAt;
}