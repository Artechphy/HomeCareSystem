package com.homecare.entity.platform;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;

@TableName("m1_service_item")
public class ServiceItemEntity {
    @TableId(value = "service_id", type = IdType.INPUT)
    public String serviceId;
    public String category;
    public String name;
    public Integer defaultDurationMin;
    public BigDecimal hourlyRate;
    public Boolean isActive;
    public String description;
}
