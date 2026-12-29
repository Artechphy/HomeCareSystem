package com.homecare.service.agreement;

import com.homecare.domain.agreement.M4Exception;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.controller.agreement.M4Requests;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 条款校验单元测试：周/月规则互斥、分钟合计、服务去重、金额与窗口合法性（不依赖数据库）。 */
class TermsValidatorTest {

    // validate() 只做纯规则判断，不触碰 Mapper，可用 null 注入
    private final TermsValidator validator = new TermsValidator(null, null);

    @Test
    void acceptsValidWeeklyTermsAndSortsItemsByServiceId() {
        M4Requests.TermsInput input = new M4Requests.TermsInput("WEEKLY", List.of(5, 1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-02", 40), new M4Requests.ItemInput("SVC-01", 80)),
                new BigDecimal("2800"));
        PlanTerms terms = validator.validate(input);
        assertThat(terms.weekly()).isTrue();
        assertThat(terms.weekdays()).containsExactly(1, 5);
        assertThat(terms.items()).extracting(item -> item.serviceId()).containsExactly("SVC-01", "SVC-02");
        assertThat(terms.totalMinutes()).isEqualTo(120);
        assertThat(terms.monthlySalary().toPlainString()).isEqualTo("2800.00");
    }

    @Test
    void acceptsMonthlyTermsWithDay31() {
        M4Requests.TermsInput input = new M4Requests.TermsInput("MONTHLY", null, 31,
                LocalTime.of(8, 30), LocalTime.of(10, 30),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), BigDecimal.ZERO);
        PlanTerms terms = validator.validate(input);
        assertThat(terms.weekly()).isFalse();
        assertThat(terms.monthDay()).isEqualTo(31);
        assertThat(terms.weekdays()).isNull();
    }

    @Test
    void rejectsWeeklyRuleCarryingMonthDay() {
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), 15,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
    }

    @Test
    void rejectsMonthlyRuleWithoutMonthDayOrWithWeekdays() {
        expectInvalid(new M4Requests.TermsInput("MONTHLY", null, null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("MONTHLY", List.of(1), 15,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("MONTHLY", null, 32,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
    }

    @Test
    void rejectsWeekdayOutOfRangeOrDuplicated() {
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(0), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1, 1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
    }

    @Test
    void rejectsMinutesNotMatchingWindowOrZeroItems() {
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 119)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(), new BigDecimal("2800")));
    }

    @Test
    void rejectsDuplicateServicesAndNonMinuteWindow() {
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 60), new M4Requests.ItemInput("SVC-01", 60)),
                new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0, 30), LocalTime.of(11, 0, 30),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(11, 0), LocalTime.of(9, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("2800")));
    }

    @Test
    void rejectsNegativeOrOverPreciseSalary() {
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("-1")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), new BigDecimal("12.345")));
        expectInvalid(new M4Requests.TermsInput("WEEKLY", List.of(1), null,
                LocalTime.of(9, 0), LocalTime.of(11, 0),
                List.of(new M4Requests.ItemInput("SVC-01", 120)), null));
    }

    private void expectInvalid(M4Requests.TermsInput input) {
        assertThatThrownBy(() -> validator.validate(input))
                .isInstanceOfSatisfying(M4Exception.class, error -> assertThat(error.code()).isEqualTo(14004));
    }
}
