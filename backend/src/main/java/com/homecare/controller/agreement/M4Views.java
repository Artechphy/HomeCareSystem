package com.homecare.controller.agreement;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** M4 HTTP 响应视图，字段与 contracts/shared/development-kit/openapi/home-care.json 的 M4 schema 对齐。 */
public final class M4Views {
    private M4Views() {}

    public record ItemView(String serviceId, int minutes) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TermsView(
            String frequency,
            List<Integer> weekdays,
            Integer monthDay,
            @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @JsonFormat(pattern = "HH:mm") LocalTime endTime,
            List<ItemView> items,
            BigDecimal monthlySalary) {}

    public record WindowView(
            LocalDate serviceDate,
            @JsonFormat(pattern = "HH:mm") LocalTime startTime,
            @JsonFormat(pattern = "HH:mm") LocalTime endTime) {}

    public record CollisionView(LocalDate serviceDate, String reason) {}

    public record ScheduleView(List<WindowView> windows, List<String> skippedMonths, List<CollisionView> conflicts) {}

    /** 14003 排期冲突的 data 载荷：只给出日期与通用原因，不泄露其他合同参与方。 */
    public record ConflictsView(List<CollisionView> conflicts) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ContractView(
            String contractId,
            String status,
            LocalDate startDate,
            LocalDate endDate,
            String planId,
            Integer versionNo,
            TermsView terms,
            String pendingChangeId,
            String elderId,
            String workerId) {}

    public record VoteView(String actorId, boolean approved, OffsetDateTime createdAt) {}

    public record ChangeView(
            String changeId,
            String contractId,
            String kind,
            String planId,
            String proposerId,
            String status,
            LocalDate effectiveDate,
            String reason,
            TermsView terms,
            List<VoteView> votes) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record OccurrenceView(String visitId, String planId, LocalDate serviceDate, String status, String orderId) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeltaView(String kind, LocalDate serviceDate, String orderId, String reason) {}

    public record AdjustmentView(
            String reviewerId, BigDecimal oldAmount, BigDecimal newAmount, String reason, OffsetDateTime createdAt) {}

    public record BillView(
            String settlementId,
            String settlementType,
            String refId,
            String elderId,
            String workerId,
            String periodLabel,
            BigDecimal amount,
            String status,
            OffsetDateTime createdAt) {}

    public record PayrollView(
            BillView bill,
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal baseAmount,
            List<DeltaView> differences,
            List<AdjustmentView> adjustments) {}
}
