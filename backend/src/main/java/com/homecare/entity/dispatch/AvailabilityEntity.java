package com.homecare.entity.dispatch;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalTime;

/** m2_availability：劳务发布的单日可接单时段（左闭右开）。 */
@TableName("m2_availability")
public class AvailabilityEntity {
    @TableId(value = "availability_id", type = IdType.INPUT)
    public String availabilityId;
    public String workerId;
    public LocalDate serviceDate;
    public LocalTime startTime;
    public LocalTime endTime;
}
