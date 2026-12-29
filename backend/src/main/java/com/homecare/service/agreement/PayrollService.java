package com.homecare.service.agreement;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.common.api.PageResult;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.visit.VisitTypes.Evidence;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.domain.agreement.Ids;
import com.homecare.domain.agreement.M4Error;
import com.homecare.domain.agreement.M4Exception;
import com.homecare.domain.agreement.Money;
import com.homecare.domain.agreement.Times;
import com.homecare.entity.agreement.M4AdjustmentEntity;
import com.homecare.entity.agreement.M4ChangeEntity;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import com.homecare.entity.agreement.M4PeriodSettlementEntity;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import com.homecare.mapper.agreement.AdjustmentMapper;
import com.homecare.mapper.agreement.ChangeMapper;
import com.homecare.mapper.agreement.ContractMapper;
import com.homecare.mapper.agreement.OccurrenceMapper;
import com.homecare.mapper.agreement.PlanMapper;
import com.homecare.mapper.agreement.SettlementMapper;
import com.homecare.controller.agreement.M4Views;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * M4-05 固定月薪：按自然月 [月初,次月初) 防重；次月初或管理员补跑时对照每个应执行发生项与 M3 凭证，
 * 把首尾不足整月、月内调薪、暂停、请假、提前解除、缺勤、未决、异常或证据缺失写入 differences，
 * 金额始终保留约定额（不自动扣减）；管理员复核只允许一次并同事务写入 m4_adjustment 台账。
 */
@Service
public class PayrollService {

    private static final DateTimeFormatter LABEL_MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final OccurrenceMapper occurrences;
    private final SettlementMapper settlements;
    private final AdjustmentMapper adjustments;
    private final FulfillmentFacade fulfillment;
    private final ActivationService activation;
    private final M4ViewAssembler assembler;
    private final Clock clock;

    public PayrollService(ContractMapper contracts, PlanMapper plans, ChangeMapper changes,
                          OccurrenceMapper occurrences, SettlementMapper settlements, AdjustmentMapper adjustments,
                          FulfillmentFacade fulfillment, ActivationService activation,
                          M4ViewAssembler assembler, Clock clock) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.occurrences = occurrences;
        this.settlements = settlements;
        this.adjustments = adjustments;
        this.fulfillment = fulfillment;
        this.activation = activation;
        this.assembler = assembler;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ 月末核算

    /** 管理员月末核算或补跑：正常无差异转 RECORDED；有差异保持 PENDING 并列出；结案后只读。 */
    @Transactional(rollbackFor = Exception.class)
    public M4Views.PayrollView closeMonth(String contractId, LocalDate periodStart) {
        return doCloseMonth(contractId, periodStart);
    }

    /** 月初调度用：失败（周期未结束/不在合同期/无适用条款等）静默跳过，不影响其他合同。 */
    @Transactional(rollbackFor = Exception.class)
    public void closeMonthQuietly(String contractId, LocalDate periodStart) {
        try {
            doCloseMonth(contractId, periodStart);
        } catch (M4Exception | BusinessException ignored) {
            // 周期未结束、合同未生效或当月无适用条款：交由管理员按需补跑
        }
    }

    private M4Views.PayrollView doCloseMonth(String contractId, LocalDate periodStart) {
        if (periodStart == null || periodStart.getDayOfMonth() != 1) {
            throw M4Error.INVALID_TERMS.exception("periodStart 须为自然月首日");
        }
        if (contractId == null || contractId.isBlank()) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        M4ServiceContractEntity contract = contracts.lockByContractId(contractId);
        if (contract == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        OffsetDateTime now = Times.now(clock);
        LocalDate today = Times.today(clock);
        activation.applyDueChanges(contract, today, now);

        LocalDate periodEnd = periodStart.plusMonths(1);
        if (!isSettleable(contract.status)) {
            throw M4Error.STATE_CONFLICT.exception("合同尚未生效或已拒绝，不能核算月薪");
        }
        if (periodStart.isAfter(contract.endDate) || !periodEnd.isAfter(contract.startDate)) {
            throw M4Error.INVALID_TERMS.exception("该自然月不在合同期内");
        }
        if (today.isBefore(periodEnd)) {
            throw M4Error.PAYROLL_CONFLICT.exception("薪资周期尚未结束，请在次月初核算或待期末补跑");
        }
        M4PeriodSettlementEntity existing = settlements.lockByPeriod(contract.contractId, periodStart, periodEnd);
        if (existing != null) {
            if (!"PENDING".equals(existing.status)) {
                // 已登记或已复核结案：只读返回，不再改写历史台账
                return assembler.payrollView(existing);
            }
            BigDecimal base = Money.stored(existing.baseAmount);
            List<M4Views.DeltaView> differences = computeDifferences(contract, periodStart, periodEnd, now);
            String status = differences.isEmpty() ? "RECORDED" : "PENDING";
            String stored = assembler.writeDeltas(differences);
            settlements.updateComputed(existing.settlementId, base, status, stored);
            existing.amount = base;
            existing.status = status;
            existing.differences = stored;
            return assembler.payrollView(existing);
        }
        BigDecimal base = computeBaseAmount(contract, periodStart, periodEnd);
        List<M4Views.DeltaView> differences = computeDifferences(contract, periodStart, periodEnd, now);
        String status = differences.isEmpty() ? "RECORDED" : "PENDING";
        return assembler.payrollView(createSettlement(contract, periodStart, periodEnd, base, status, differences, now));
    }

    private boolean isSettleable(String status) {
        return "ACTIVE".equals(status) || "PAUSED".equals(status)
                || "TERMINATED".equals(status) || "EXPIRED".equals(status);
    }

    // ------------------------------------------------------------------ 管理员复核

    @Transactional(rollbackFor = Exception.class)
    public M4Views.PayrollView review(UserPrincipal principal, String settlementId, BigDecimal amount, String reason) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (principal.role() != RoleCode.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (amount == null || !Money.isValid(amount)) {
            throw M4Error.INVALID_TERMS.exception("复核金额须为非负数且最多两位小数");
        }
        if (reason == null || reason.isBlank() || reason.trim().length() > 1000) {
            throw M4Error.INVALID_TERMS.exception("复核理由必填且不超过 1000 字符");
        }
        if (settlementId == null || settlementId.isBlank()) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("账单不存在");
        }
        M4PeriodSettlementEntity settlement = settlements.lockBySettlementId(settlementId);
        if (settlement == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("账单不存在");
        }
        if (!"PENDING".equals(settlement.status)) {
            throw M4Error.PAYROLL_CONFLICT.exception("账单已登记或已复核，只允许一次最终复核");
        }
        LocalDate today = Times.today(clock);
        if (today.isBefore(settlement.periodEnd)) {
            throw M4Error.PAYROLL_CONFLICT.exception("薪资周期尚未结束，不能复核结案");
        }
        assertNoUnresolved(settlement);
        OffsetDateTime now = Times.now(clock);
        BigDecimal oldAmount = Money.stored(settlement.amount);
        BigDecimal newAmount = Money.stored(amount);
        String newStatus = newAmount.compareTo(oldAmount) == 0 ? "RECORDED" : "ADJUSTED";
        settlements.updateReviewed(settlement.settlementId, newAmount, newStatus);
        M4AdjustmentEntity adjustment = new M4AdjustmentEntity();
        adjustment.adjustmentId = Ids.adjustmentId();
        adjustment.settlementId = settlement.settlementId;
        adjustment.reviewerId = principal.userId();
        adjustment.reason = reason.trim();
        adjustment.createdAt = now;
        adjustment.oldAmount = oldAmount;
        adjustment.newAmount = newAmount;
        adjustments.insertAdjustment(adjustment);
        settlement.amount = newAmount;
        settlement.status = newStatus;
        return assembler.payrollView(settlement);
    }

    /** 存在未结束工单或争议（IN_SERVICE / PENDING_CONFIRM / EXCEPTION）时拒绝结案。 */
    private void assertNoUnresolved(M4PeriodSettlementEntity settlement) {
        for (M4OccurrenceEntity occurrence : occurrences.selectBetween(settlement.contractId,
                settlement.periodStart, settlement.periodEnd)) {
            if ("CANCELLED".equals(occurrence.status)) {
                continue;
            }
            Evidence evidence = fulfillment.evidence(new Key(Source.CONTRACT, occurrence.visitId)).orElse(null);
            if (evidence == null || evidence.order() == null) {
                continue;
            }
            State state = evidence.order().status();
            if (state == State.IN_SERVICE || state == State.PENDING_CONFIRM || state == State.EXCEPTION) {
                throw M4Error.PAYROLL_CONFLICT.exception(
                        "存在未决工单或争议（" + occurrence.serviceDate + "），请处理后再复核");
            }
        }
    }

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResult<M4Views.PayrollView> listPayroll(UserPrincipal principal, String status, String contractId,
                                                       int page, int pageSize) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        String filterUser = principal.role() == RoleCode.ADMIN ? null : principal.userId();
        String statusFilter = status == null || status.isBlank() ? null : status.trim();
        String contractFilter = contractId == null || contractId.isBlank() ? null : contractId.trim();
        IPage<M4PeriodSettlementEntity> result = settlements.selectPayrollPage(
                new Page<>(page, pageSize), statusFilter, contractFilter, filterUser);
        List<M4Views.PayrollView> items = result.getRecords().stream().map(assembler::payrollView).toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    // ------------------------------------------------------------------ 日终：创建当月计划账单

    /** 自然月开始为合同创建当月 PENDING 计划账单（金额为约定额，不代表已确认收入）。 */
    @Transactional(rollbackFor = Exception.class)
    public void ensureMonthlySettlement(String contractId, LocalDate monthStart) {
        if (monthStart == null || monthStart.getDayOfMonth() != 1 || contractId == null) {
            return;
        }
        LocalDate today = Times.today(clock);
        if (monthStart.isAfter(today)) {
            return;
        }
        LocalDate periodEnd = monthStart.plusMonths(1);
        M4ServiceContractEntity contract = contracts.lockByContractId(contractId);
        if (contract == null || !isSettleable(contract.status)) {
            return;
        }
        if (monthStart.isAfter(contract.endDate) || !periodEnd.isAfter(contract.startDate)) {
            return;
        }
        if (settlements.selectByPeriod(contractId, monthStart, periodEnd) != null) {
            return;
        }
        BigDecimal base;
        try {
            base = computeBaseAmount(contract, monthStart, periodEnd);
        } catch (M4Exception noApplicableTerms) {
            return;
        }
        createSettlement(contract, monthStart, periodEnd, base, "PENDING", List.of(), Times.now(clock));
    }

    private M4PeriodSettlementEntity createSettlement(M4ServiceContractEntity contract, LocalDate periodStart,
                                                      LocalDate periodEnd, BigDecimal base, String status,
                                                      List<M4Views.DeltaView> differences, OffsetDateTime now) {
        M4PeriodSettlementEntity entity = new M4PeriodSettlementEntity();
        entity.settlementId = Ids.settlementId();
        entity.contractId = contract.contractId;
        entity.elderId = contract.elderId;
        entity.workerId = contract.workerId;
        entity.periodLabel = periodStart.format(LABEL_MONTH) + " 合同月薪";
        entity.amount = Money.stored(base);
        entity.status = status;
        entity.createdAt = now;
        entity.baseAmount = Money.stored(base);
        entity.periodStart = periodStart;
        entity.periodEnd = periodEnd;
        entity.differences = assembler.writeDeltas(differences);
        settlements.insertSettlement(entity);
        return entity;
    }

    // ------------------------------------------------------------------ 约定额与差异

    /** 月初适用约定额（同日替换时优先 EFFECTIVE 及更高版本）；月初没有版本时取该月首个适用版本；整月无版本时退到最近一次生效版本。 */
    BigDecimal computeBaseAmount(M4ServiceContractEntity contract, LocalDate periodStart, LocalDate periodEnd) {
        List<M4RecurringPlanEntity> applicable = applicablePlans(contract.contractId, periodStart, periodEnd);
        if (applicable.isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("该月没有适用的条款版本");
        }
        M4RecurringPlanEntity coveringStart = null;
        for (M4RecurringPlanEntity plan : applicable) {
            if (!periodStart.isBefore(plan.effectiveFrom) && periodStart.isBefore(plan.effectiveTo)) {
                if (coveringStart == null || isPreferredPlan(plan, coveringStart)) {
                    coveringStart = plan;
                }
            }
        }
        if (coveringStart != null) {
            return Money.stored(coveringStart.monthlySalary);
        }
        applicable.sort((left, right) -> {
            int cmp = left.effectiveFrom.compareTo(right.effectiveFrom);
            if (cmp != 0) return cmp;
            return isPreferredPlan(left, right) ? -1 : 1;
        });
        for (M4RecurringPlanEntity plan : applicable) {
            if (!plan.effectiveFrom.isBefore(periodStart) && plan.effectiveFrom.isBefore(periodEnd)) {
                return Money.stored(plan.monthlySalary);
            }
        }
        M4RecurringPlanEntity latestBefore = null;
        for (M4RecurringPlanEntity plan : applicable) {
            if (plan.effectiveFrom.isBefore(periodStart)
                    && (latestBefore == null || plan.effectiveFrom.isAfter(latestBefore.effectiveFrom)
                    || (plan.effectiveFrom.equals(latestBefore.effectiveFrom) && isPreferredPlan(plan, latestBefore)))) {
                latestBefore = plan;
            }
        }
        if (latestBefore != null) {
            return Money.stored(latestBefore.monthlySalary);
        }
        throw M4Error.INVALID_TERMS.exception("该月没有适用的条款版本");
    }

    private static boolean isPreferredPlan(M4RecurringPlanEntity candidate, M4RecurringPlanEntity current) {
        boolean candEffective = "EFFECTIVE".equals(candidate.status);
        boolean currEffective = "EFFECTIVE".equals(current.status);
        if (candEffective != currEffective) {
            return candEffective;
        }
        int candVer = candidate.versionNo == null ? 0 : candidate.versionNo;
        int currVer = current.versionNo == null ? 0 : current.versionNo;
        return candVer > currVer;
    }

    /** 与该自然月有交集的已生效/被替代条款版本（PROPOSED/REJECTED 不计）。 */
    private List<M4RecurringPlanEntity> applicablePlans(String contractId, LocalDate periodStart, LocalDate periodEnd) {
        List<M4RecurringPlanEntity> result = new ArrayList<>();
        for (M4RecurringPlanEntity plan : plans.selectByContract(contractId)) {
            if (!"EFFECTIVE".equals(plan.status) && !"SUPERSEDED".equals(plan.status)) {
                continue;
            }
            if (plan.effectiveFrom.isBefore(periodEnd) && plan.effectiveTo.isAfter(periodStart)) {
                result.add(plan);
            }
        }
        return result;
    }

    /** 对照计划、变更与每个应执行发生项的履约凭证，列出所有差异（不计算扣款金额）。 */
    List<M4Views.DeltaView> computeDifferences(M4ServiceContractEntity contract, LocalDate periodStart,
                                               LocalDate periodEnd, OffsetDateTime now) {
        List<M4Views.DeltaView> deltas = new ArrayList<>();

        // 1) 首尾不足整月
        if (contract.startDate.isAfter(periodStart)) {
            deltas.add(new M4Views.DeltaView("PARTIAL_MONTH", contract.startDate, null,
                    "合同起日在该月内，首月不足整月"));
        }
        if (contract.endDate.isBefore(periodEnd.minusDays(1))) {
            deltas.add(new M4Views.DeltaView("PARTIAL_MONTH", contract.endDate, null,
                    "合同止日在该月内，末月不足整月"));
        }

        // 2) 月内调薪或条款版本变化：月内出现新版本（versionNo>1）或同月存在不同约定额
        List<M4RecurringPlanEntity> applicable = applicablePlans(contract.contractId, periodStart, periodEnd);
        Set<BigDecimal> distinctSalaries = applicable.stream()
                .map(plan -> Money.stored(plan.monthlySalary).stripTrailingZeros())
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
        M4RecurringPlanEntity newVersionInMonth = null;
        for (M4RecurringPlanEntity plan : applicable) {
            if (plan.versionNo != null && plan.versionNo > 1
                    && !plan.effectiveFrom.isBefore(periodStart) && plan.effectiveFrom.isBefore(periodEnd)) {
                if (newVersionInMonth == null || plan.effectiveFrom.isBefore(newVersionInMonth.effectiveFrom)) {
                    newVersionInMonth = plan;
                }
            }
        }
        if (newVersionInMonth != null || distinctSalaries.size() > 1) {
            LocalDate changedOn = newVersionInMonth != null ? newVersionInMonth.effectiveFrom : periodStart;
            deltas.add(new M4Views.DeltaView("TERMS_CHANGED", changedOn, null,
                    "月内条款版本或月薪发生变更，固定月薪需人工核对"));
        }

        // 3) 月内已批准的暂停、恢复、请假、提前解除（按日期分别保留活发生项与已取消项，避免旧 CANCELLED 覆盖活行）
        List<M4OccurrenceEntity> allMonthOccurrences = occurrences.selectBetween(contract.contractId, periodStart, periodEnd);
        Map<LocalDate, M4OccurrenceEntity> cancelledByDate = new java.util.LinkedHashMap<>();
        List<M4OccurrenceEntity> liveOccurrences = new ArrayList<>();
        for (M4OccurrenceEntity row : allMonthOccurrences) {
            if ("CANCELLED".equals(row.status)) {
                cancelledByDate.putIfAbsent(row.serviceDate, row);
            } else {
                liveOccurrences.add(row);
            }
        }
        for (M4ChangeEntity change : changes.selectAcceptedBetween(contract.contractId, periodStart, periodEnd)) {
            switch (change.kind) {
                case "PAUSE" -> deltas.add(new M4Views.DeltaView("PAUSE", change.effectiveDate, null,
                        "当月暂停服务，固定月薪需人工核对"));
                case "RESUME" -> deltas.add(new M4Views.DeltaView("RESUME", change.effectiveDate, null,
                        "当月恢复服务，需按实际履约核对"));
                case "LEAVE" -> {
                    M4OccurrenceEntity cancelled = cancelledByDate.get(change.effectiveDate);
                    deltas.add(new M4Views.DeltaView("LEAVE", change.effectiveDate,
                            cancelled == null ? null : cancelled.orderId, "已批准请假，当日服务取消"));
                }
                case "TERMINATE" -> deltas.add(new M4Views.DeltaView("TERMINATION", change.effectiveDate, null,
                        "提前解除合同，当月服务未满整月"));
                default -> { }
            }
        }

        // 4) 逐个应执行发生项对照 M3 履约凭证（仅扫描非 CANCELLED 活发生项；整月无发生项单独列入差异）
        for (M4OccurrenceEntity occurrence : liveOccurrences) {
            inspectOccurrence(occurrence, deltas);
        }
        if (liveOccurrences.isEmpty()) {
            deltas.add(new M4Views.DeltaView("NO_OCCURRENCE", periodStart, null,
                    "该月没有应履约发生项（整月暂停、跳过整月或无可执行日期），固定月薪需人工核对"));
        }
        return deltas;
    }

    private void inspectOccurrence(M4OccurrenceEntity occurrence, List<M4Views.DeltaView> deltas) {
        Optional<Evidence> maybe = fulfillment.evidence(new Key(Source.CONTRACT, occurrence.visitId));
        if (maybe.isEmpty() || maybe.get().order() == null) {
            deltas.add(new M4Views.DeltaView("EVIDENCE_MISSING", occurrence.serviceDate, occurrence.orderId,
                    "缺少履约凭证"));
            return;
        }
        Evidence evidence = maybe.get();
        State state = evidence.order().status();
        String orderId = occurrence.orderId != null ? occurrence.orderId : evidence.order().orderId();
        switch (state) {
            case COMPLETED -> {
                if (evidence.checkinAt() == null || evidence.checkoutAt() == null) {
                    deltas.add(new M4Views.DeltaView("EVIDENCE_MISSING", occurrence.serviceDate, orderId,
                            "签到或签退凭证缺失"));
                } else if (evidence.confirmedAt() == null) {
                    deltas.add(new M4Views.DeltaView("UNSETTLED", occurrence.serviceDate, orderId,
                            "工单已完成但尚未经老人确认"));
                } else if (evidence.exceptionKinds() != null && !evidence.exceptionKinds().isEmpty()) {
                    deltas.add(new M4Views.DeltaView("EXCEPTION", occurrence.serviceDate, orderId,
                            "履约存在异常记录：" + String.join("、", evidence.exceptionKinds())));
                }
            }
            case TERMINATED -> deltas.add(new M4Views.DeltaView("TERMINATED", occurrence.serviceDate, orderId,
                    "工单已终止，未完成履约"));
            case CANCELLED -> deltas.add(new M4Views.DeltaView("ORDER_CANCELLED", occurrence.serviceDate, orderId,
                    "工单已取消，未履约"));
            case PENDING_VISIT -> deltas.add(new M4Views.DeltaView("ABSENT", occurrence.serviceDate, orderId,
                    "到期未履约（缺勤或未上门）"));
            case IN_SERVICE -> deltas.add(new M4Views.DeltaView("UNSETTLED", occurrence.serviceDate, orderId,
                    "工单仍在上门中，未完成"));
            case PENDING_CONFIRM -> deltas.add(new M4Views.DeltaView("UNSETTLED", occurrence.serviceDate, orderId,
                    "工单待老人确认"));
            case EXCEPTION -> deltas.add(new M4Views.DeltaView("EXCEPTION", occurrence.serviceDate, orderId,
                    "工单存在异常或争议"));
            default -> deltas.add(new M4Views.DeltaView("UNSETTLED", occurrence.serviceDate, orderId,
                    "工单状态未定（" + state + "）"));
        }
    }
}
