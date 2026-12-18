package com.homecare.m1.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homecare.core.auth.RoleCode;
import com.homecare.core.auth.UserStatus;

@TableName("m1_user")
public class UserEntity {
    @TableId(value = "user_id", type = IdType.INPUT)
    public String userId;
    public RoleCode role;
    public String name;
    public String phone;
    public UserStatus status;
}
