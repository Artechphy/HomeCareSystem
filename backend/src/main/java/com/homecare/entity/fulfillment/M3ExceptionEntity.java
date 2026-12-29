package com.homecare.entity.fulfillment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.OffsetDateTime;

/** 异常事实与审核轨迹（m3_exception）。 */
@TableName("m3_exception")
public class M3ExceptionEntity {
    @TableId(value = "case_id", type = IdType.INPUT)
    public String caseId;
    public String orderId;
    public String kind;
    public String reportedBy;
    public String reason;
    public OffsetDateTime createdAt;
    public String decision;
    public String reviewerId;
    public String reviewNote;
    public OffsetDateTime reviewedAt;
}