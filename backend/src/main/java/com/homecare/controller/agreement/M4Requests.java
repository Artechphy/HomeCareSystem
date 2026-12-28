package com.homecare.controller.agreement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** M4 HTTP 请求体，与 OpenAPI Proposal / Terms / Amend / Approval / CloseMonth / Review 对齐。 */
public final class M4Requests {
    private M4Requests() {}

    public record TermsInput(
            String frequency,
            List<Integer> weekdays,
            Integer monthDay,
            LocalTime startTime,
            LocalTime endTime,
            List<ItemInput> items,
            BigDecimal monthlySalary) {}

    public record ItemInput(String serviceId, Integer minutes) {}

    public record ProposalInput(
            String counterpartyId,
            String requestId,
            LocalDate startDate,
            LocalDate endDate,
            TermsInput terms,
            String renewedFrom) {}

    public record AmendInput(String kind, LocalDate effectiveDate, String reason, TermsInput terms) {}

    public record DecisionInput(Boolean approved) {}

    public record CloseMonthInput(LocalDate periodStart) {}

    public record ReviewInput(BigDecimal amount, String reason) {}
}
