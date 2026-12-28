package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/** 参与方对特定请求的不可覆盖决定（m4_confirmation）。 */
@TableName("m4_confirmation")
public class M4ConfirmationEntity {
    public String changeId;
    public String actorId;
    public Boolean approved;
    public OffsetDateTime createdAt;
}
