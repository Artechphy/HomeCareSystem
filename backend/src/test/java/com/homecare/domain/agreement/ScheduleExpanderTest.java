package com.homecare.domain.agreement;

import com.homecare.contract.visit.VisitTypes.Item;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 纯 JDK 单元测试：周期展开（ADR-006）与金额/标识工具，不依赖数据库或 Spring 容器。 */
class ScheduleExpanderTest {

    private final ScheduleExpander expander = new ScheduleExpander();

    @Test
    void weeklyRuleExpandsEveryMondayOfJanuary2027() {
        PlanTerms terms = weekly(List.of(1));
        ScheduleExpander.Expansion expansion = expander.expand(terms,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 2, 1));
        assertThat(expansion.dates()).containsExactly(
                LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 11),
                LocalDate.of(2027, 1, 18), LocalDate.of(2027, 1, 25));
        assertThat(expansion.skippedMonths()).isEmpty();
    }

    @Test
    void weeklyRuleSupportsMultipleIsoWeekdaysSortedByDate() {
        PlanTerms terms = weekly(List.of(7, 3));
        ScheduleExpander.Expansion expansion = expander.expand(terms,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 12));
        // 2027-01-03 周日、01-06 周三、01-10 周日、01-11? 周一不匹配
        assertThat(expansion.dates()).containsExactly(
                LocalDate.of(2027, 1, 3), LocalDate.of(2027, 1, 6), LocalDate.of(2027, 1, 10));
    }

    @Test
    void monthlyDay31SkipsFebruaryWithoutShiftingToMonthEnd() {
        PlanTerms terms = monthly(31);
        ScheduleExpander.Expansion expansion = expander.expand(terms,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 1));
        assertThat(expansion.dates()).containsExactly(
                LocalDate.of(2027, 1, 31), LocalDate.of(2027, 3, 31));
        assertThat(expansion.skippedMonths()).containsExactly("2027-02");
    }

    @Test
    void monthlyDay29SkipsNonLeapFebruaryButKeepsLeapFebruary() {
        PlanTerms terms = monthly(29);
        ScheduleExpander.Expansion nonLeap = expander.expand(terms,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 1));
        assertThat(nonLeap.dates()).containsExactly(LocalDate.of(2027, 1, 29), LocalDate.of(2027, 3, 29));
        assertThat(nonLeap.skippedMonths()).containsExactly("2027-02");

        ScheduleExpander.Expansion leap = expander.expand(terms,
                LocalDate.of(2028, 2, 1), LocalDate.of(2028, 3, 1));
        assertThat(leap.dates()).containsExactly(LocalDate.of(2028, 2, 29));
        assertThat(leap.skippedMonths()).isEmpty();
    }

    @Test
    void expansionIsHalfOpenOnBothBounds() {
        PlanTerms terms = weekly(List.of(1));
        // 2027-01-04 是周一：起点包含、终点排除
        ScheduleExpander.Expansion expansion = expander.expand(terms,
                LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 11));
        assertThat(expansion.dates()).containsExactly(LocalDate.of(2027, 1, 4));
        assertThat(expander.expand(terms, LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 5)).dates()).isEmpty();
    }

    @Test
    void monthlyZeroOccurrencesWhenShortMonthOnly() {
        PlanTerms terms = monthly(31);
        ScheduleExpander.Expansion expansion = expander.expand(terms,
                LocalDate.of(2027, 2, 1), LocalDate.of(2027, 3, 1));
        assertThat(expansion.dates()).isEmpty();
        assertThat(expansion.skippedMonths()).containsExactly("2027-02");
    }

    @Test
    void moneyKeepsTwoDecimalsInStorageAndStripsTrailingZerosInJson() {
        assertThat(Money.json(new BigDecimal("2800.00"))).isEqualByComparingTo("2800");
        assertThat(Money.json(new BigDecimal("2800.00")).scale()).isZero();
        assertThat(Money.json(new BigDecimal("86.70")).toPlainString()).isEqualTo("86.7");
        assertThat(Money.stored(new BigDecimal("2600")).toPlainString()).isEqualTo("2600.00");
        assertThat(Money.isValid(new BigDecimal("0"))).isTrue();
        assertThat(Money.isValid(new BigDecimal("-0.01"))).isFalse();
        assertThat(Money.isValid(new BigDecimal("12.345"))).isFalse();
        assertThat(Money.isValid(null)).isFalse();
    }

    @Test
    void occurrenceVisitIdIsStablePerPlanAndDateAndFitsColumn() {
        String first = Ids.occurrenceVisitId("P1", LocalDate.of(2027, 1, 4));
        String again = Ids.occurrenceVisitId("P1", LocalDate.of(2027, 1, 4));
        String otherDay = Ids.occurrenceVisitId("P1", LocalDate.of(2027, 1, 11));
        String otherPlan = Ids.occurrenceVisitId("P2", LocalDate.of(2027, 1, 4));
        assertThat(first).isEqualTo(again).startsWith("V").hasSize(17);
        assertThat(first).isNotEqualTo(otherDay).isNotEqualTo(otherPlan);
        assertThat(Ids.previewVisitId("seed", LocalDate.of(2027, 1, 4))).startsWith("PV").hasSize(16);
        assertThat(Ids.contractId()).startsWith("C").hasSize(17);
        assertThat(Ids.settlementId()).startsWith("B").hasSize(17);
    }

    private static PlanTerms weekly(List<Integer> weekdays) {
        return new PlanTerms("WEEKLY", weekdays, null, LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new Item("SVC-01", 120)), new BigDecimal("2800.00"));
    }

    private static PlanTerms monthly(int day) {
        return new PlanTerms("MONTHLY", null, day, LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new Item("SVC-01", 120)), new BigDecimal("2800.00"));
    }
}
