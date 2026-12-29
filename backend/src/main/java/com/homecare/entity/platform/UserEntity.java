package com.homecare.entity.platform;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserStatus;

@TableName("m1_user")
public class UserEntity {
    @TableId(value = "user_id", type = IdType.INPUT)
    public String userId;
    public RoleCode role;
    public String name;
    public String phone;
    public UserStatus status;
}
