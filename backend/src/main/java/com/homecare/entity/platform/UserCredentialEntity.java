package com.homecare.entity.platform;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.OffsetDateTime;

@TableName("sys_user_credential")
public class UserCredentialEntity {
    @TableId(value = "user_id", type = IdType.INPUT)
    public String userId;
    public String passwordHash;
    public OffsetDateTime updatedAt;
}
