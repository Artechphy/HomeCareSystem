package com.homecare.service.agreement;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes;
import com.homecare.contract.visit.VisitTypes.Conflict;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Order;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.contract.visit.WorkOrderFacade;
import com.homecare.domain.agreement.Ids;
import com.homecare.domain.agreement.M4Error;
import com.homecare.domain.agreement.M4Exception;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.domain.agreement.ScheduleExpander;
import com.homecare.domain.agreement.Times;
import com.homecare.domain.dispatch.M2ConflictException;
import com.homecare.domain.dispatch.M2Exception;
import com.homecare.entity.agreement.M4ChangeEntity;
import com.homecare.entity.agreement.M4ConfirmationEntity;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import com.homecare.mapper.agreement.ChangeMapper;
import com.homecare.mapper.agreement.ConfirmationMapper;
import com.homecare.mapper.agreement.ContractMapper;
import com.homecare.mapper.agreement.OccurrenceMapper;
import com.homecare.mapper.agreement.PlanMapper;
import com.homecare.controller.agreement.M4Views;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * M4-03/M4-04 表决与落地：
 * 双方表决在锁住请求与合同后于同一事务内完成第二票、发生项、共享双锁、批量工单、回填工单与状态切换；
 * 任一步失败整体回滚。改约在确认时完成重排（新版本按生效区间读取），暂停/恢复/解除在生效日到期时落地。
 */
@Service
public class ActivationService {

    private static final String SYSTEM = "SYSTEM";

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final ConfirmationMapper confirmations;
    private final OccurrenceMapper occurrences;
    private final TermsValidator termsValidator;
    private final ScheduleExpander expander;
    private final TimeResourceFacade timeResource;
    private final WorkOrderFacade workOrders;
    private final M4ViewAssembler assembler;
    private final Clock clock;

    public ActivationService(ContractMapper contracts, PlanMapper plans, ChangeMapper changes,
                             ConfirmationMapper confirmations, OccurrenceMapper occurrences,
                             TermsValidator termsValidator, ScheduleExpander expander,
                             TimeResourceFacade timeResource, WorkOrderFacade workOrders,
                             M4ViewAssembler assembler, Clock clock) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.confirmations = confirmations;
        this.occurrences = occurrences;
        this.termsValidator = termsValidator;
        this.expander = expander;
        this.timeResource = timeResource;
        this.workOrders = workOrders;
        this.assembler = assembler;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ 表决入口

    @Transactional(rollbackFor = Exception.class)
    public M4Views.ContractView decide(UserPrincipal principal, String changeId, Boolean approved) {
        if (approved == null) {
            throw M4Error.INVALID_TERMS.exception("缺少表决意见 approved");
        }
        if (principal == null || (principal.role() != RoleCode.ELDER && principal.role() != RoleCode.WORKER)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (changeId == null || changeId.isBlank()) {
            throw new M4Exception(14001, M4Error.CONTRACT_NOT_FOUND.status(), M4Error.CONTRACT_NOT_FOUND.message(), null);
        }
        M4ChangeEntity change = changes.lockByChangeId(changeId);
        if (change == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("变更请求不存在");
        }
        M4ServiceContractEntity contract = contracts.lockByContractId(change.contractId);
        if (contract == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        String actorId = principal.userId();
        if (!actorId.equals(contract.elderId) && !actorId.equals(contract.workerId)) {
            // 非合同参与方（含伪造确认人）：不写任何票、不触碰锁
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        M4ConfirmationEntity existing = confirmations.selectOne(changeId, actorId);
        if (existing != null) {
            if (!Boolean.valueOf(approved).equals(existing.approved)) {
                throw M4Error.STATE_CONFLICT.exception("已表决，不可更改决定；请加载当前版本");
            }
            // 同决定重放：已完成的请求返回既有结果，仍待决的返回当前合同，不新增票/锁/单
            return assembler.contractView(contract);
        }
        if (!"PENDING".equals(change.status)) {
            throw M4Error.STATE_CONFLICT.exception("该请求已结束，请刷新后重新发起");
        }

        OffsetDateTime now = Times.now(clock);
        LocalDate today = Times.today(clock);
        applyDueChanges(contract, today, now);

        assertLifecyclePrecondition(contract, change.kind);

        M4ConfirmationEntity vote = new M4ConfirmationEntity();
        vote.changeId = changeId;
        vote.actorId = actorId;
        vote.approved = approved;
        vote.createdAt = now;
        try {
            confirmations.insertConfirmation(vote);
        } catch (DataIntegrityViolationException duplicate) {
            throw M4Error.STATE_CONFLICT.exception("已表决，不可重复提交");
        }

        if (!approved) {
            reject(contract, change);
            return assembler.contractView(contracts.selectByContractId(contract.contractId));
        }

        Set<String> approvedActors = new HashSet<>();
        for (M4ConfirmationEntity row : confirmations.selectByChange(changeId)) {
            if (Boolean.TRUE.equals(row.approved)) {
                approvedActors.add(row.actorId);
            }
        }
        if (approvedActors.contains(contract.elderId) && approvedActors.contains(contract.workerId)) {
            executeApproved(contract, change, now, today);
        }
        return assembler.contractView(contracts.selectByContractId(contract.contractId));
    }

    private void reject(M4ServiceContractEntity contract, M4ChangeEntity change) {
        changes.updateStatus(change.changeId, "REJECTED");
        switch (change.kind) {
            case "SIGN" -> {
                plans.updateStatus(change.planId, "REJECTED");
                contracts.updateStatus(contract.contractId, "REJECTED");
                contract.status = "REJECTED";
            }
            case "AMEND", "RESUME" -> plans.updateStatus(change.planId, "REJECTED");
            default -> { }
        }
    }

    private void assertLifecyclePrecondition(M4ServiceContractEntity contract, String kind) {
        String status = contract.status;
        boolean allowed = switch (kind) {
            case "SIGN" -> "PENDING_CONFIRM".equals(status);
            case "AMEND", "LEAVE", "PAUSE" -> "ACTIVE".equals(status);
            case "RESUME" -> "PAUSED".equals(status);
            case "TERMINATE" -> "ACTIVE".equals(status) || "PAUSED".equals(status);
            default -> false;
        };
        if (!allowed) {
            throw M4Error.STATE_CONFLICT.exception("合同当前状态（" + status + "）不允许执行 " + kind);
        }
    }

    private void executeApproved(M4ServiceContractEntity contract, M4ChangeEntity change,
                                 OffsetDateTime now, LocalDate today) {
        M4RecurringPlanEntity plan = plans.lockByPlanId(change.planId);
        if (plan == null || !plan.contractId.equals(contract.contractId)) {
            throw M4Error.STATE_CONFLICT.exception("请求引用的条款版本与合同不一致");
        }
        switch (change.kind) {
            case "SIGN" -> {
                if (!"PROPOSED".equals(plan.status) || plan.versionNo != 1) {
                    throw M4Error.STATE_CONFLICT.exception("签约引用的条款版本无效");
                }
                executeSign(contract, change, plan, now);
            }
            case "AMEND" -> {
                if (!"PROPOSED".equals(plan.status) || plan.versionNo != plans.maxVersionNo(contract.contractId)) {
                    throw M4Error.STATE_CONFLICT.exception("改约引用了旧版条款，请刷新后重新发起");
                }
                executeAmend(contract, change, plan, now);
            }
            case "RESUME" -> {
                if (!"PROPOSED".equals(plan.status) || plan.versionNo != plans.maxVersionNo(contract.contractId)) {
                    throw M4Error.STATE_CONFLICT.exception("恢复引用了旧版条款，请刷新后重新发起");
                }
                if (!change.effectiveDate.isAfter(today)) {
                    executeResume(contract, change, plan, now);
                } else {
                    // 已批准但尚未到生效日：合同保持暂停，待每日任务在生效日落地
                    changes.updateStatus(change.changeId, "ACCEPTED");
                }
            }
            case "LEAVE" -> executeLeave(contract, change, plan, now);
            case "PAUSE" -> {
                if (!change.effectiveDate.isAfter(today)) {
                    executePause(contract, change, now);
                } else {
                    // 已批准但尚未到生效日：待每日任务或到期后的写入落地
                    changes.updateStatus(change.changeId, "ACCEPTED");
                }
            }
            case "TERMINATE" -> {
                if (!change.effectiveDate.isAfter(today)) {
                    executeTerminate(contract, change, now);
                } else {
                    changes.updateStatus(change.changeId, "ACCEPTED");
                }
            }
            default -> throw M4Error.STATE_CONFLICT.exception("未知的变更类型");
        }
    }

    // ------------------------------------------------------------------ 到期落地

    /** 把该合同已批准且到期的生命周期变动按生效日顺序落地；须在已锁合同行的事务中调用。 */
    public void applyDueChanges(M4ServiceContractEntity contract, LocalDate today, OffsetDateTime now) {
        if ("PENDING_CONFIRM".equals(contract.status) || "REJECTED".equals(contract.status)) {
            return;
        }
        for (M4ChangeEntity change : changes.selectAcceptedLifecycle(contract.contractId)) {
            if (change.effectiveDate.isAfter(today)) {
                break;
            }
            if (confirmations.selectOne(change.changeId, SYSTEM) != null) {
                continue;
            }
            switch (change.kind) {
                case "PAUSE" -> {
                    if ("ACTIVE".equals(contract.status)) {
                        executePause(contract, change, now);
                    } else {
                        markSystem(change.changeId, now);
                    }
                }
                case "RESUME" -> {
                    if ("PAUSED".equals(contract.status)) {
                        executeResume(contract, change, plans.lockByPlanId(change.planId), now);
                    } else {
                        markSystem(change.changeId, now);
                    }
                }
                case "TERMINATE" -> {
                    if ("ACTIVE".equals(contract.status) || "PAUSED".equals(contract.status)) {
                        executeTerminate(contract, change, now);
                    } else {
                        markSystem(change.changeId, now);
                    }
                }
                default -> { }
            }
        }
    }

    /** 供每日任务逐合同补跑（独立事务，锁合同行）。 */
    @Transactional(rollbackFor = Exception.class)
    public void catchUpContract(String contractId) {
        M4ServiceContractEntity contract = contracts.lockByContractId(contractId);
        if (contract == null || "PENDING_CONFIRM".equals(contract.status) || "REJECTED".equals(contract.status)) {
            return;
        }
        applyDueChanges(contract, Times.today(clock), Times.now(clock));
    }

    // ------------------------------------------------------------------ 各类型执行

    private void executeSign(M4ServiceContractEntity contract, M4ChangeEntity change,
                             M4RecurringPlanEntity plan, OffsetDateTime now) {
        PlanTerms terms = termsValidator.loadTerms(plan);
        ScheduleExpander.Expansion expansion = expander.expand(terms, plan.effectiveFrom, plan.effectiveTo);
        if (expansion.dates().isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("所选周期在合同期内没有任何可执行日期");
        }
        List<LocalDate> started = expansion.dates().stream()
                .filter(day -> !startsInFuture(day, terms.startTime(), now))
                .toList();
        if (!started.isEmpty()) {
            List<M4Views.CollisionView> conflicts = started.stream()
                    .map(day -> new M4Views.CollisionView(day, "服务时段已开始"))
                    .toList();
            throw conflictOf(conflicts);
        }
        List<Visit> visits = buildVisits(contract, plan, terms, expansion.dates());
        allocateAndCreate(contract, plan, visits);
        activatePlan(plan);
        contracts.updateStatus(contract.contractId, "ACTIVE");
        contract.status = "ACTIVE";
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    private void executeAmend(M4ServiceContractEntity contract, M4ChangeEntity change,
                              M4RecurringPlanEntity newPlan, OffsetDateTime now) {
        if (!"ACTIVE".equals(contract.status)) {
            throw M4Error.STATE_CONFLICT.exception("只有生效中的合同可以改约");
        }
        PlanTerms newTerms = termsValidator.loadTerms(newPlan);
        LocalDate effective = change.effectiveDate;

        // 1) 取消受影响的尚未开始安排（真实取消工单并释放双方占用），已开工/历史不发生项不动
        cancelUpcoming(contract.contractId, effective, now, "合同变更：" + change.reason);

        // 2) 缩短或替代所有覆盖生效日及之后的 EFFECTIVE 版本（兼容多版本改约）
        boolean touchedAny = false;
        for (M4RecurringPlanEntity plan : plans.selectByContract(contract.contractId)) {
            if (!"EFFECTIVE".equals(plan.status) || !plan.effectiveTo.isAfter(effective)) {
                continue;
            }
            touchedAny = true;
            if (plan.effectiveFrom.isBefore(effective)) {
                plans.updateEffectiveTo(plan.planId, effective);
                plan.effectiveTo = effective;
            } else {
                plans.updateStatus(plan.planId, "SUPERSEDED");
                plan.status = "SUPERSEDED";
            }
        }
        if (!touchedAny) {
            throw M4Error.STATE_CONFLICT.exception("生效日没有适用的条款版本");
        }

        // 3) 新版本只重排尚未开始的未来安排，跳过已获批请假日及仍有效的日期（如当日已开工）
        Set<LocalDate> leaveDates = new HashSet<>();
        for (M4ChangeEntity leave : changes.selectAcceptedByKind(contract.contractId, "LEAVE", null)) {
            leaveDates.add(leave.effectiveDate);
        }
        Set<LocalDate> liveDates = new HashSet<>();
        for (M4OccurrenceEntity row : occurrences.selectByContract(contract.contractId)) {
            if (!"CANCELLED".equals(row.status)) {
                liveDates.add(row.serviceDate);
            }
        }
        ScheduleExpander.Expansion expansion = expander.expand(newTerms, newPlan.effectiveFrom, newPlan.effectiveTo);
        List<LocalDate> dates = expansion.dates().stream()
                .filter(day -> !leaveDates.contains(day))
                .filter(day -> !liveDates.contains(day))
                .filter(day -> startsInFuture(day, newTerms.startTime(), now))
                .toList();
        if (dates.isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("变更后没有可执行的发生项");
        }
        List<Visit> visits = buildVisits(contract, newPlan, newTerms, dates);
        allocateAndCreate(contract, newPlan, visits);
        activatePlan(newPlan);
        contracts.updateStatus(contract.contractId, "ACTIVE");
        contract.status = "ACTIVE";
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    private void executeResume(M4ServiceContractEntity contract, M4ChangeEntity change,
                               M4RecurringPlanEntity newPlan, OffsetDateTime now) {
        if (newPlan == null || !newPlan.contractId.equals(contract.contractId)) {
            throw M4Error.STATE_CONFLICT.exception("恢复引用的条款版本不存在");
        }
        PlanTerms terms = termsValidator.loadTerms(newPlan);

        // 已批准的请假日不再补回
        Set<LocalDate> leaveDates = new HashSet<>();
        for (M4ChangeEntity leave : changes.selectAcceptedByKind(contract.contractId, "LEAVE", null)) {
            leaveDates.add(leave.effectiveDate);
        }
        Set<LocalDate> liveDates = new HashSet<>();
        for (M4OccurrenceEntity row : occurrences.selectByContract(contract.contractId)) {
            if (!"CANCELLED".equals(row.status)) {
                liveDates.add(row.serviceDate);
            }
        }
        ScheduleExpander.Expansion expansion = expander.expand(terms, newPlan.effectiveFrom, newPlan.effectiveTo);
        List<LocalDate> dates = expansion.dates().stream()
                .filter(day -> !leaveDates.contains(day))
                .filter(day -> !liveDates.contains(day))
                .filter(day -> startsInFuture(day, terms.startTime(), now))
                .toList();
        if (dates.isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("恢复后没有可执行的发生项");
        }
        List<Visit> visits = buildVisits(contract, newPlan, terms, dates);
        allocateAndCreate(contract, newPlan, visits);
        activatePlan(newPlan);
        contracts.updateStatus(contract.contractId, "ACTIVE");
        contract.status = "ACTIVE";
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    private void executeLeave(M4ServiceContractEntity contract, M4ChangeEntity change,
                              M4RecurringPlanEntity plan, OffsetDateTime now) {
        if (!"ACTIVE".equals(contract.status)) {
            throw M4Error.STATE_CONFLICT.exception("只有生效中的合同可以请假");
        }
        M4OccurrenceEntity occurrence = occurrences.selectLiveOnDate(contract.contractId, change.effectiveDate);
        if (occurrence == null || !"SCHEDULED".equals(occurrence.status) || occurrence.orderId == null) {
            throw M4Error.STATE_CONFLICT.exception("指定日期没有可请假的未来安排，请刷新后重试");
        }
        M4RecurringPlanEntity occurrencePlan = plans.selectByPlanId(occurrence.planId);
        if (occurrencePlan == null || !startsInFuture(occurrence.serviceDate, occurrencePlan.startTime, now)) {
            throw M4Error.STATE_CONFLICT.exception("该次服务已开始，不可请假");
        }
        Key key = new Key(Source.CONTRACT, occurrence.visitId);
        workOrders.cancel(key, "合同请假：" + change.reason);
        timeResource.release(key);
        occurrences.updateStatus(occurrence.visitId, "CANCELLED");
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    private void executePause(M4ServiceContractEntity contract, M4ChangeEntity change, OffsetDateTime now) {
        LocalDate effective = change.effectiveDate;
        cancelUpcoming(contract.contractId, effective, now, "合同暂停：" + change.reason);
        for (M4RecurringPlanEntity plan : plans.selectByContract(contract.contractId)) {
            if (!"EFFECTIVE".equals(plan.status) || !plan.effectiveTo.isAfter(effective)) {
                continue;
            }
            if (plan.effectiveFrom.isBefore(effective)) {
                plans.updateEffectiveTo(plan.planId, effective);
                plan.effectiveTo = effective;
            } else {
                plans.updateStatus(plan.planId, "SUPERSEDED");
                plan.status = "SUPERSEDED";
            }
        }
        contracts.updateStatus(contract.contractId, "PAUSED");
        contract.status = "PAUSED";
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    private void executeTerminate(M4ServiceContractEntity contract, M4ChangeEntity change, OffsetDateTime now) {
        LocalDate effective = change.effectiveDate;
        cancelUpcoming(contract.contractId, effective, now, "合同解除：" + change.reason);
        for (M4RecurringPlanEntity plan : plans.selectByContract(contract.contractId)) {
            if (!"EFFECTIVE".equals(plan.status) || !plan.effectiveTo.isAfter(effective)) {
                continue;
            }
            if (plan.effectiveFrom.isBefore(effective)) {
                plans.updateEffectiveTo(plan.planId, effective);
                plan.effectiveTo = effective;
            } else {
                plans.updateStatus(plan.planId, "SUPERSEDED");
                plan.status = "SUPERSEDED";
            }
        }
        contracts.updateStatus(contract.contractId, "TERMINATED");
        contract.status = "TERMINATED";
        changes.updateStatus(change.changeId, "ACCEPTED");
        markSystem(change.changeId, now);
    }

    // ------------------------------------------------------------------ 公共步骤

    /**
     * 同一事务内：重新校验双锁 → 写发生项 → 批量建单 → 回填 orderId。
     * 任一步失败抛出异常，由外层事务整体回滚（包括已取消的旧工单、已释放的占用与第二票）。
     */
    private void allocateAndCreate(M4ServiceContractEntity contract, M4RecurringPlanEntity plan, List<Visit> visits) {
        List<Conflict> conflicts = timeResource.check(visits);
        if (conflicts != null && !conflicts.isEmpty()) {
            throw conflictOf(collisionViews(conflicts));
        }
        try {
            timeResource.lockAll(visits);
        } catch (M2Exception lockFailure) {
            if (lockFailure.code() != 12003) {
                throw lockFailure;
            }
            List<M4Views.CollisionView> exact = List.of();
            if (lockFailure instanceof M2ConflictException conflictEx && !conflictEx.conflictDates().isEmpty()) {
                exact = conflictEx.conflictDates().stream()
                        .map(date -> new M4Views.CollisionView(date, "时间资源占用冲突"))
                        .toList();
            }
            if (!exact.isEmpty()) {
                throw conflictOf(exact);
            }
            List<M4Views.CollisionView> fallback = visits.stream()
                    .map(visit -> new M4Views.CollisionView(visit.window().serviceDate(), "时间资源占用冲突"))
                    .toList();
            throw conflictOf(fallback);
        }
        for (Visit visit : visits) {
            M4OccurrenceEntity occurrence = new M4OccurrenceEntity();
            occurrence.visitId = visit.key().visitId();
            occurrence.contractId = contract.contractId;
            occurrence.planId = plan.planId;
            occurrence.serviceDate = visit.window().serviceDate();
            occurrence.status = "SCHEDULED";
            occurrence.orderId = null;
            try {
                occurrences.insertOccurrence(occurrence);
            } catch (DataIntegrityViolationException duplicate) {
                throw conflictOf(List.of(new M4Views.CollisionView(visit.window().serviceDate(), "日期已有有效发生项")));
            }
        }
        List<Order> orders = workOrders.createAll(visits);
        for (Order order : orders) {
            occurrences.updateOrderId(order.visit().key().visitId(), order.orderId());
        }
    }

    private void cancelUpcoming(String contractId, LocalDate fromInclusive, OffsetDateTime now, String reason) {
        for (M4OccurrenceEntity occurrence : occurrences.selectByContract(contractId)) {
            if (!"SCHEDULED".equals(occurrence.status) || occurrence.serviceDate.isBefore(fromInclusive)) {
                continue;
            }
            M4RecurringPlanEntity plan = plans.selectByPlanId(occurrence.planId);
            if (plan == null || !startsInFuture(occurrence.serviceDate, plan.startTime, now)) {
                continue;
            }
            Key key = new Key(Source.CONTRACT, occurrence.visitId);
            if (occurrence.orderId != null) {
                workOrders.cancel(key, reason);
            }
            timeResource.release(key);
            occurrences.updateStatus(occurrence.visitId, "CANCELLED");
            occurrence.status = "CANCELLED";
        }
    }

    private void activatePlan(M4RecurringPlanEntity plan) {
        try {
            plans.updateStatus(plan.planId, "EFFECTIVE");
        } catch (DataIntegrityViolationException overlap) {
            throw M4Error.STATE_CONFLICT.exception("条款版本生效区间重叠，请刷新后重试");
        }
        plan.status = "EFFECTIVE";
    }

    private void markSystem(String changeId, OffsetDateTime now) {
        M4ConfirmationEntity marker = new M4ConfirmationEntity();
        marker.changeId = changeId;
        marker.actorId = SYSTEM;
        marker.approved = true;
        marker.createdAt = now;
        confirmations.insertConfirmationIdempotent(marker);
    }

    private List<Visit> buildVisits(M4ServiceContractEntity contract, M4RecurringPlanEntity plan,
                                    PlanTerms terms, List<LocalDate> dates) {
        List<Item> items = terms.items();
        List<Visit> visits = new ArrayList<>(dates.size());
        for (LocalDate day : dates) {
            String visitId = Ids.occurrenceVisitId(plan.planId, day);
            visits.add(new Visit(
                    new Key(Source.CONTRACT, visitId),
                    contract.contractId,
                    plan.planId,
                    contract.elderId,
                    contract.workerId,
                    new Window(day, terms.startTime(), terms.endTime()),
                    items));
        }
        return visits;
    }

    private boolean startsInFuture(LocalDate day, java.time.LocalTime startTime, OffsetDateTime now) {
        return day.atTime(startTime).atOffset(Times.OFFSET).isAfter(now);
    }

    /** 覆盖指定日期的 EFFECTIVE 版本；没有时退到该日之前最近生效的版本。 */
    private M4RecurringPlanEntity planCovering(String contractId, LocalDate date) {
        List<M4RecurringPlanEntity> versions = plans.selectByContract(contractId);
        for (M4RecurringPlanEntity plan : versions) {
            if ("EFFECTIVE".equals(plan.status) && !date.isBefore(plan.effectiveFrom) && date.isBefore(plan.effectiveTo)) {
                return plan;
            }
        }
        return latestEffectivePlan(contractId);
    }

    private M4RecurringPlanEntity latestEffectivePlan(String contractId) {
        M4RecurringPlanEntity chosen = null;
        for (M4RecurringPlanEntity plan : plans.selectByContract(contractId)) {
            if (!"EFFECTIVE".equals(plan.status) && !"SUPERSEDED".equals(plan.status)) {
                continue;
            }
            if (chosen == null || plan.versionNo > chosen.versionNo
                    || (plan.versionNo == chosen.versionNo && plan.effectiveFrom.isAfter(chosen.effectiveFrom))) {
                chosen = plan;
            }
        }
        return chosen;
    }

    private M4Exception conflictOf(List<M4Views.CollisionView> conflicts) {
        Map<LocalDate, M4Views.CollisionView> distinct = new LinkedHashMap<>();
        for (M4Views.CollisionView conflict : conflicts) {
            distinct.putIfAbsent(conflict.serviceDate(), conflict);
        }
        return new M4Exception(M4Error.SCHEDULE_CONFLICT.code(), M4Error.SCHEDULE_CONFLICT.status(),
                M4Error.SCHEDULE_CONFLICT.message(), new M4Views.ConflictsView(new ArrayList<>(distinct.values())));
    }

    /** M2 只返回日期与通用原因；对外统一为不含参与方的描述。 */
    static List<M4Views.CollisionView> collisionViews(List<Conflict> conflicts) {
        Map<LocalDate, M4Views.CollisionView> distinct = new LinkedHashMap<>();
        for (Conflict conflict : conflicts) {
            LocalDate date = conflict.date();
            String reason = switch (String.valueOf(conflict.reason())) {
                case "发生项已释放不可复活" -> "时间资源冲突（已释放）";
                case "发生项内容变化" -> "时间资源冲突";
                default -> "时间资源冲突";
            };
            if (date != null) {
                distinct.putIfAbsent(date, new M4Views.CollisionView(date, reason));
            }
        }
        return new ArrayList<>(distinct.values());
    }

}
