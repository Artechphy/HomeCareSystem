package com.homecare.domain.agreement;

import com.homecare.contract.visit.VisitTypes.Item;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * 校验后的合同条款（一个不可变条款版本）。
 * 周规则只含 weekdays，月规则只含 monthDay；items 已按 serviceId 升序去重且分钟合计等于窗口长度。
 */
public record PlanTerms(
        String frequency,
        List<Integer> weekdays,
        Integer monthDay,
        LocalTime startTime,
        LocalTime endTime,
        List<Item> items,
        BigDecimal monthlySalary) {

    public boolean weekly() {
        return "WEEKLY".equals(frequency);
    }

    public int totalMinutes() {
        return items.stream().mapToInt(Item::minutes).sum();
    }
}
