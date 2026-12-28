package com.homecare.entity.agreement;

import com.baomidou.mybatisplus.annotation.TableName;

/** 周规则指定 ISO 星期（m4_recurring_plan_weekday）。 */
@TableName("m4_recurring_plan_weekday")
public class M4RecurringPlanWeekdayEntity {
    public String planId;
    public Integer weekday;
}
