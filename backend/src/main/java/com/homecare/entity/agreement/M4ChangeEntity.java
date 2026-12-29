package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 双方确认的签约、变更或暂停等请求（m4_change）。 */
@TableName("m4_change")
public class M4ChangeEntity {
    @TableId(value = "change_id", type = IdType.INPUT)
    public String changeId;
    public String contractId;
    public String planId;
    public String kind;
    public LocalDate effectiveDate;
    public String proposerId;
    public String reason;
    public String status;
    public OffsetDateTime createdAt;
}
