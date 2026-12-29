package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** 不可变条款版本，生效区间左闭右开（m4_recurring_plan）。 */
@TableName("m4_recurring_plan")
public class M4RecurringPlanEntity {
    @TableId(value = "plan_id", type = IdType.INPUT)
    public String planId;
    public String contractId;
    public Integer versionNo;
    public String frequency;
    public Integer monthDay;
    public LocalTime startTime;
    public LocalTime endTime;
    public LocalDate effectiveFrom;
    public LocalDate effectiveTo;
    public String status;
    public BigDecimal monthlySalary;
}
