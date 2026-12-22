package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalTime;

/** m2_time_window_slot：一次访问为双方各锁一行，跨轨统一排他（PG gist EXCLUDE）。 */
@TableName("m2_time_window_slot")
public class TimeWindowSlotEntity {
    @TableId(value = "slot_id", type = IdType.INPUT)
    public String slotId;
    public String ownerId;
    /** ELDER / WORKER */
    public String ownerRole;
    /** RESERVATION / CONTRACT */
    public String sourceType;
    public String sourceId;
    /** 指派号或合同发生项号 */
    public String visitId;
    /** LOCKED / RELEASED */
    public String status;
    public LocalDate serviceDate;
    public LocalTime startTime;
    public LocalTime endTime;
}
