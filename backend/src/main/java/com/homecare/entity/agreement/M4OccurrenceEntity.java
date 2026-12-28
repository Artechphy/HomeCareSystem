package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;

/** 展开后每次上门的稳定标识（m4_occurrence）。 */
@TableName("m4_occurrence")
public class M4OccurrenceEntity {
    @TableId(value = "visit_id", type = IdType.INPUT)
    public String visitId;
    public String contractId;
    public String planId;
    public LocalDate serviceDate;
    public String status;
    public String orderId;
}
