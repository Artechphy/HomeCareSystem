package com.homecare.entity.platform;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homecare.auth.RoleCode;
import java.math.BigDecimal;

@TableName("m1_worker_profile")
public class WorkerProfileEntity {
    @TableId(value = "user_id", type = IdType.INPUT)
    public String userId;
    public RoleCode userRole;
    public BigDecimal rating;
    public Integer completedOrders;
    public String availableSummary;
}
