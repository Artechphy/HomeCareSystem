package com.homecare.domain.agreement;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 周期规则展开器（ADR-006）：
 * 按日期升序生成 [fromInclusive, toExclusive) 内的所有服务日。
 * 周规则取 ISO 星期集合（周一=1）；月规则取 1–31 日，短月缺失则整月跳过并记录 yyyy-MM，不挪到月末。
 */
@Component
public class ScheduleExpander {

    public record Expansion(List<LocalDate> dates, List<String> skippedMonths) {}

    public Expansion expand(PlanTerms terms, LocalDate fromInclusive, LocalDate toExclusive) {
        if (terms == null || fromInclusive == null || toExclusive == null || !fromInclusive.isBefore(toExclusive)) {
            return new Expansion(List.of(), List.of());
        }
        if (!terms.weekly()) {
            return expandMonthly(terms, fromInclusive, toExclusive);
        }
        Set<Integer> weekdays = new HashSet<>(terms.weekdays());
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate day = fromInclusive; day.isBefore(toExclusive); day = day.plusDays(1)) {
            if (weekdays.contains(day.getDayOfWeek().getValue())) {
                dates.add(day);
            }
        }
        return new Expansion(List.copyOf(dates), List.of());
    }

    private Expansion expandMonthly(PlanTerms terms, LocalDate fromInclusive, LocalDate toExclusive) {
        int monthDay = terms.monthDay();
        List<LocalDate> dates = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        YearMonth cursor = YearMonth.from(fromInclusive);
        YearMonth last = YearMonth.from(toExclusive.minusDays(1));
        while (!cursor.isAfter(last)) {
            if (monthDay > cursor.lengthOfMonth()) {
                skipped.add(cursor.toString());
            } else {
                LocalDate candidate = cursor.atDay(monthDay);
                if (!candidate.isBefore(fromInclusive) && candidate.isBefore(toExclusive)) {
                    dates.add(candidate);
                }
            }
            cursor = cursor.plusMonths(1);
        }
        return new Expansion(List.copyOf(dates), List.copyOf(skipped));
    }
}
