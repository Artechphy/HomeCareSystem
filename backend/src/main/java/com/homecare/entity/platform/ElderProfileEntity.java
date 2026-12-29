package com.homecare.entity.platform;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homecare.auth.RoleCode;

@TableName("m1_elder_profile")
public class ElderProfileEntity {
    @TableId(value = "user_id", type = IdType.INPUT)
    public String userId;
    public RoleCode userRole;
    public Integer age;
    public String address;
    public String emergencyNote;
}
