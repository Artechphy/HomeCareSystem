package com.homecare.service.agreement;

import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes.Conflict;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.domain.agreement.Ids;
import com.homecare.domain.agreement.M4Error;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.domain.agreement.ScheduleExpander;
import com.homecare.domain.agreement.Times;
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
import com.homecare.controller.agreement.M4Requests;
import com.homecare.controller.agreement.M4Views;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * M4-04 变更提议与影响预览：AMEND 复制完整新条款版本，RESUME 复制暂停前条款为新版本，
 * PAUSE/LEAVE/TERMINATE 引用当前版本；待决期间不可重复提交，已批准未生效的同类生命周期变动不可叠加。
 */
@Service
public class ChangeService {

    private static final Set<String> KINDS = Set.of("AMEND", "PAUSE", "RESUME", "LEAVE", "TERMINATE");

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final ConfirmationMapper confirmations;
    private final OccurrenceMapper occurrences;
    private final TermsValidator termsValidator;
    private final ScheduleExpander expander;
    private final M1PlatformFacade platform;
    private final TimeResourceFacade timeResource;
    private final ActivationService activation;
    private final M4ViewAssembler assembler;
    private final Clock clock;

    public ChangeService(ContractMapper contracts, PlanMapper plans, ChangeMapper changes,
                         ConfirmationMapper confirmations, OccurrenceMapper occurrences,
                         TermsValidator termsValidator, ScheduleExpander expander, M1PlatformFacade platform,
                         TimeResourceFacade timeResource, ActivationService activation,
                         M4ViewAssembler assembler, Clock clock) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.confirmations = confirmations;
        this.occurrences = occurrences;
        this.termsValidator = termsValidator;
        this.expander = expander;
        this.platform = platform;
        this.timeResource = timeResource;
        this.activation = activation;
        this.assembler = assembler;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ 提议变更

    @Transactional(rollbackFor = Exception.class)
    public M4Views.ChangeView proposeChange(UserPrincipal principal, String contractId, M4Requests.AmendInput input) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (input == null) {
            throw M4Error.INVALID_TERMS.exception("缺少变更内容");
        }
        String kind = input.kind() == null ? "" : input.kind().trim();
        if (!KINDS.contains(kind)) {
            throw M4Error.INVALID_TERMS.exception("变更类型只能是 AMEND、PAUSE、RESUME、LEAVE 或 TERMINATE");
        }
        String reason = input.reason() == null ? "" : input.reason().trim();
        if (reason.isEmpty() || reason.length() > 1000) {
            throw M4Error.INVALID_TERMS.exception("变更原因必填且不超过 1000 字符");
        }
        if (input.effectiveDate() == null) {
            throw M4Error.INVALID_TERMS.exception("变更生效日必填");
        }
        M4ServiceContractEntity contract = contracts.lockByContractId(contractId == null ? "" : contractId);
        if (contract == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        M4Access.requireParty(principal, contract);

        OffsetDateTime now = Times.now(clock);
        LocalDate today = Times.today(clock);
        activation.applyDueChanges(contract, today, now);
        assertPrecondition(contract, kind);

        if (changes.selectPendingByContract(contract.contractId) != null) {
            throw M4Error.STATE_CONFLICT.exception("已有待确认的请求，待决期间不可重复提交");
        }
        for (M4ChangeEntity accepted : changes.selectAcceptedByKind(contract.contractId, kind, today)) {
            if (confirmations.selectOne(accepted.changeId, "SYSTEM") == null) {
                throw M4Error.STATE_CONFLICT.exception("已有已批准但尚未生效的同类变动，落地前不可叠加");
            }
        }
        LocalDate effectiveDate = input.effectiveDate();
        if (effectiveDate.isBefore(today)) {
            throw M4Error.INVALID_TERMS.exception("变更生效日不得早于今天（双方确认当日）");
        }
        if (effectiveDate.isAfter(contract.endDate)) {
            throw M4Error.INVALID_TERMS.exception("变更生效日不得晚于合同截止日");
        }
        boolean hasTerms = input.terms() != null;
        String planId;
        int versionNo = plans.maxVersionNo(contract.contractId) + 1;

        switch (kind) {
            case "AMEND" -> {
                if (!hasTerms) {
                    throw M4Error.INVALID_TERMS.exception("改约必须给出完整的新条款");
                }
                PlanTerms terms = termsValidator.validate(input.terms());
                termsValidator.validateCatalogAndSkills(platform, contract.workerId, terms);
                M4RecurringPlanEntity plan = newProposedPlan(contract, versionNo, terms, effectiveDate,
                        contract.endDate.plusDays(1));
                plans.insertPlan(plan);
                termsValidator.insertRules(plan.planId, terms);
                planId = plan.planId;
            }
            case "RESUME" -> {
                if (hasTerms) {
                    throw M4Error.INVALID_TERMS.exception("恢复不需要提交条款，系统复制暂停前的条款为新版本");
                }
                M4RecurringPlanEntity paused = pausedPlan(contract);
                if (paused == null) {
                    throw M4Error.STATE_CONFLICT.exception("找不到可恢复的条款版本");
                }
                PlanTerms terms = termsValidator.loadTerms(paused);
                termsValidator.validateCatalogAndSkills(platform, contract.workerId, terms);
                M4RecurringPlanEntity plan = newProposedPlan(contract, versionNo, terms, effectiveDate,
                        contract.endDate.plusDays(1));
                plans.insertPlan(plan);
                termsValidator.insertRules(plan.planId, terms);
                planId = plan.planId;
            }
            case "LEAVE" -> {
                if (hasTerms) {
                    throw M4Error.INVALID_TERMS.exception("请假不需要提交条款");
                }
                M4OccurrenceEntity occurrence = occurrences.selectLiveOnDate(contract.contractId, effectiveDate);
                if (occurrence == null || !"SCHEDULED".equals(occurrence.status) || occurrence.orderId == null) {
                    throw M4Error.INVALID_TERMS.exception("指定日期没有可请假的未来安排");
                }
                M4RecurringPlanEntity plan = plans.selectByPlanId(occurrence.planId);
                if (plan == null) {
                    throw M4Error.STATE_CONFLICT.exception("发生项引用的条款版本不存在");
                }
                if (!effectiveDate.atTime(plan.startTime).atOffset(Times.OFFSET).isAfter(now)) {
                    throw M4Error.INVALID_TERMS.exception("只能对尚未开始的未来安排请假");
                }
                planId = plan.planId;
            }
            default -> {
                // PAUSE / TERMINATE
                if (hasTerms) {
                    throw M4Error.INVALID_TERMS.exception("暂停或解除不需要提交条款");
                }
                M4RecurringPlanEntity plan = planCovering(contract.contractId, effectiveDate);
                if (plan == null) {
                    throw M4Error.STATE_CONFLICT.exception("生效日没有适用的条款版本");
                }
                planId = plan.planId;
            }
        }

        M4ChangeEntity change = new M4ChangeEntity();
        change.changeId = Ids.changeId();
        change.contractId = contract.contractId;
        change.planId = planId;
        change.kind = kind;
        change.effectiveDate = effectiveDate;
        change.proposerId = principal.userId();
        change.reason = reason;
        change.status = "PENDING";
        change.createdAt = now;
        try {
            changes.insertChange(change);
        } catch (DataIntegrityViolationException pendingExists) {
            throw M4Error.STATE_CONFLICT.exception("已有待确认的请求，待决期间不可重复提交");
        }
        M4ConfirmationEntity vote = new M4ConfirmationEntity();
        vote.changeId = change.changeId;
        vote.actorId = principal.userId();
        vote.approved = true;
        vote.createdAt = now;
        confirmations.insertConfirmation(vote);
        return assembler.changeView(change);
    }

    // ------------------------------------------------------------------ 预览变更影响

    @Transactional(readOnly = true)
    public M4Views.ScheduleView previewChange(UserPrincipal principal, String changeId) {
        if (changeId == null || changeId.isBlank()) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("变更请求不存在");
        }
        M4ChangeEntity change = changes.selectByChangeId(changeId);
        if (change == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("变更请求不存在");
        }
        M4ServiceContractEntity contract = contracts.selectByContractId(change.contractId);
        if (contract == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        M4Access.requireParty(principal, contract);
        M4RecurringPlanEntity plan = plans.selectByPlanId(change.planId);
        if (plan == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("条款版本不存在");
        }
        PlanTerms terms = termsValidator.loadTerms(plan);
        OffsetDateTime now = Times.now(clock);
        return switch (change.kind) {
            case "SIGN" -> previewExpansion(change, contract, plan, terms, now, Set.of(), Map.of(), Map.of());
            case "AMEND" -> previewAmend(change, contract, plan, terms, now);
            case "RESUME" -> previewResume(change, contract, plan, terms, now);
            case "PAUSE", "TERMINATE" -> previewCancellation(contract, change.effectiveDate, now);
            case "LEAVE" -> previewLeave(contract, change.effectiveDate);
            default -> new M4Views.ScheduleView(List.of(), List.of(), List.of());
        };
    }

    private M4Views.ScheduleView previewAmend(M4ChangeEntity change, M4ServiceContractEntity contract,
                                              M4RecurringPlanEntity newPlan, PlanTerms newTerms, OffsetDateTime now) {
        LocalDate effective = change.effectiveDate;
        Map<String, M4RecurringPlanEntity> planCache = new HashMap<>();
        Set<LocalDate> stayingLive = new HashSet<>();
        Map<LocalDate, M4RecurringPlanEntity> oldPlanOnDate = new HashMap<>();
        // 已获批的请假日期跨改约保留，预览与落库保持一致
        for (M4ChangeEntity leave : changes.selectAcceptedByKind(contract.contractId, "LEAVE", null)) {
            stayingLive.add(leave.effectiveDate);
        }
        for (M4OccurrenceEntity occurrence : occurrences.selectByContract(contract.contractId)) {
            if ("CANCELLED".equals(occurrence.status)) {
                continue;
            }
            M4RecurringPlanEntity occPlan = planCache.computeIfAbsent(occurrence.planId, plans::selectByPlanId);
            boolean cancellable = "SCHEDULED".equals(occurrence.status)
                    && occurrence.orderId != null
                    && !occurrence.serviceDate.isBefore(effective)
                    && occPlan != null
                    && occurrence.serviceDate.atTime(occPlan.startTime).atOffset(Times.OFFSET).isAfter(now);
            if (cancellable) {
                oldPlanOnDate.put(occurrence.serviceDate, occPlan);
            } else if (!occurrence.serviceDate.isBefore(effective)) {
                stayingLive.add(occurrence.serviceDate);
            }
        }
        return previewExpansion(change, contract, newPlan, newTerms, now, stayingLive, oldPlanOnDate, Map.of());
    }

    private M4Views.ScheduleView previewResume(M4ChangeEntity change, M4ServiceContractEntity contract,
                                               M4RecurringPlanEntity newPlan, PlanTerms newTerms, OffsetDateTime now) {
        Set<LocalDate> leaveDates = new HashSet<>();
        for (M4ChangeEntity leave : changes.selectAcceptedByKind(contract.contractId, "LEAVE", null)) {
            leaveDates.add(leave.effectiveDate);
        }
        Set<LocalDate> liveDates = new HashSet<>();
        for (M4OccurrenceEntity occurrence : occurrences.selectByContract(contract.contractId)) {
            if (!"CANCELLED".equals(occurrence.status)) {
                liveDates.add(occurrence.serviceDate);
            }
        }
        Set<LocalDate> skip = new HashSet<>(leaveDates);
        skip.addAll(liveDates);
        return previewExpansion(change, contract, newPlan, newTerms, now, skip, Map.of(), Map.of());
    }

    private M4Views.ScheduleView previewExpansion(M4ChangeEntity change, M4ServiceContractEntity contract,
                                                  M4RecurringPlanEntity plan, PlanTerms terms, OffsetDateTime now,
                                                  Set<LocalDate> skipDates,
                                                  Map<LocalDate, M4RecurringPlanEntity> selfCancellingByDate,
                                                  Map<LocalDate, String> presetConflicts) {
        ScheduleExpander.Expansion expansion = expander.expand(terms, plan.effectiveFrom, plan.effectiveTo);
        List<LocalDate> dates = expansion.dates().stream().filter(day -> !skipDates.contains(day)).toList();
        String seed = "CHG|" + change.changeId;
        List<Visit> visitsToCheck = new ArrayList<>();
        List<M4Views.WindowView> windows = new ArrayList<>();
        Map<LocalDate, String> conflicts = new TreeMap<>(presetConflicts);
        for (LocalDate day : dates) {
            windows.add(new M4Views.WindowView(day, terms.startTime(), terms.endTime()));
            if (!day.atTime(terms.startTime()).atOffset(Times.OFFSET).isAfter(now)) {
                conflicts.putIfAbsent(day, "服务时段已开始");
            }
            M4RecurringPlanEntity oldPlan = selfCancellingByDate.get(day);
            if (oldPlan == null
                    || !terms.startTime().isBefore(oldPlan.endTime)
                    || !oldPlan.startTime.isBefore(terms.endTime())) {
                // 当日无自身旧槽或新旧窗口不相交：直接整窗检查
                String visitId = Ids.previewVisitId(seed, day);
                visitsToCheck.add(new Visit(new Key(Source.CONTRACT, visitId), contract.contractId, plan.planId,
                        contract.elderId, contract.workerId,
                        new Window(day, terms.startTime(), terms.endTime()), terms.items()));
            } else {
                // 新旧窗口有交集：M2 排他锁保证旧槽内无第三方占用，只需校验 [newStart,newEnd) \ [oldStart,oldEnd) 的差集区间
                String probeServiceId = terms.items().get(0).serviceId();
                if (terms.startTime().isBefore(oldPlan.startTime)) {
                    java.time.LocalTime leftEnd = terms.endTime().isBefore(oldPlan.startTime)
                            ? terms.endTime() : oldPlan.startTime;
                    int segMinutes = (int) java.time.Duration.between(terms.startTime(), leftEnd).toMinutes();
                    visitsToCheck.add(new Visit(new Key(Source.CONTRACT, Ids.previewVisitId(seed + "|L", day)),
                            contract.contractId, plan.planId, contract.elderId, contract.workerId,
                            new Window(day, terms.startTime(), leftEnd),
                            List.of(new com.homecare.contract.visit.VisitTypes.Item(probeServiceId, segMinutes))));
                }
                if (terms.endTime().isAfter(oldPlan.endTime)) {
                    java.time.LocalTime rightStart = terms.startTime().isAfter(oldPlan.endTime)
                            ? terms.startTime() : oldPlan.endTime;
                    int segMinutes = (int) java.time.Duration.between(rightStart, terms.endTime()).toMinutes();
                    visitsToCheck.add(new Visit(new Key(Source.CONTRACT, Ids.previewVisitId(seed + "|R", day)),
                            contract.contractId, plan.planId, contract.elderId, contract.workerId,
                            new Window(day, rightStart, terms.endTime()),
                            List.of(new com.homecare.contract.visit.VisitTypes.Item(probeServiceId, segMinutes))));
                }
            }
        }
        if (!visitsToCheck.isEmpty()) {
            for (Conflict conflict : timeResource.check(visitsToCheck)) {
                LocalDate date = conflict.date();
                if (date == null) {
                    continue;
                }
                conflicts.putIfAbsent(date, AgreementService.genericReason(conflict));
            }
        }
        List<M4Views.CollisionView> conflictViews = conflicts.entrySet().stream()
                .map(entry -> new M4Views.CollisionView(entry.getKey(), entry.getValue()))
                .toList();
        return new M4Views.ScheduleView(windows, expansion.skippedMonths(), conflictViews);
    }

    /** 暂停/解除：列出将被取消的尚未开始安排（生效日起）。 */
    private M4Views.ScheduleView previewCancellation(M4ServiceContractEntity contract, LocalDate fromDate,
                                                     OffsetDateTime now) {
        Map<String, M4RecurringPlanEntity> planCache = new HashMap<>();
        List<M4Views.WindowView> windows = new ArrayList<>();
        for (M4OccurrenceEntity occurrence : occurrences.selectByContract(contract.contractId)) {
            if (!"SCHEDULED".equals(occurrence.status) || occurrence.orderId == null
                    || occurrence.serviceDate.isBefore(fromDate)) {
                continue;
            }
            M4RecurringPlanEntity plan = planCache.computeIfAbsent(occurrence.planId, plans::selectByPlanId);
            if (plan == null || !occurrence.serviceDate.atTime(plan.startTime).atOffset(Times.OFFSET).isAfter(now)) {
                continue;
            }
            windows.add(new M4Views.WindowView(occurrence.serviceDate, plan.startTime, plan.endTime));
        }
        return new M4Views.ScheduleView(windows, List.of(), List.of());
    }

    /** 请假：列出被取消的那一次未来服务。 */
    private M4Views.ScheduleView previewLeave(M4ServiceContractEntity contract, LocalDate date) {
        M4OccurrenceEntity occurrence = occurrences.selectLiveOnDate(contract.contractId, date);
        if (occurrence == null || !"SCHEDULED".equals(occurrence.status)) {
            return new M4Views.ScheduleView(List.of(), List.of(), List.of());
        }
        M4RecurringPlanEntity plan = plans.selectByPlanId(occurrence.planId);
        if (plan == null) {
            return new M4Views.ScheduleView(List.of(), List.of(), List.of());
        }
        return new M4Views.ScheduleView(
                List.of(new M4Views.WindowView(date, plan.startTime, plan.endTime)), List.of(), List.of());
    }

    // ------------------------------------------------------------------ 内部工具

    private void assertPrecondition(M4ServiceContractEntity contract, String kind) {
        String status = contract.status;
        boolean allowed = switch (kind) {
            case "AMEND", "LEAVE", "PAUSE" -> "ACTIVE".equals(status);
            case "RESUME" -> "PAUSED".equals(status);
            case "TERMINATE" -> "ACTIVE".equals(status) || "PAUSED".equals(status);
            default -> false;
        };
        if (!allowed) {
            throw M4Error.STATE_CONFLICT.exception("合同当前状态（" + status + "）不允许发起 " + kind);
        }
    }

    private M4RecurringPlanEntity newProposedPlan(M4ServiceContractEntity contract, int versionNo, PlanTerms terms,
                                                  LocalDate effectiveFrom, LocalDate effectiveTo) {
        M4RecurringPlanEntity plan = new M4RecurringPlanEntity();
        plan.planId = Ids.planId();
        plan.contractId = contract.contractId;
        plan.versionNo = versionNo;
        plan.frequency = terms.frequency();
        plan.monthDay = terms.monthDay();
        plan.startTime = terms.startTime();
        plan.endTime = terms.endTime();
        plan.effectiveFrom = effectiveFrom;
        plan.effectiveTo = effectiveTo;
        plan.status = "PROPOSED";
        plan.monthlySalary = terms.monthlySalary();
        return plan;
    }

    /** 暂停前（或最后一次生效）的条款版本：优先最近一次已批准的 PAUSE 所引用的版本。 */
    private M4RecurringPlanEntity pausedPlan(M4ServiceContractEntity contract) {
        List<M4ChangeEntity> pauses = changes.selectAcceptedByKind(contract.contractId, "PAUSE", null);
        for (int index = pauses.size() - 1; index >= 0; index--) {
            M4RecurringPlanEntity plan = plans.selectByPlanId(pauses.get(index).planId);
            if (plan != null) {
                return plan;
            }
        }
        M4RecurringPlanEntity latest = null;
        for (M4RecurringPlanEntity plan : plans.selectByContract(contract.contractId)) {
            if ("EFFECTIVE".equals(plan.status) || "SUPERSEDED".equals(plan.status)) {
                if (latest == null || plan.versionNo > latest.versionNo) {
                    latest = plan;
                }
            }
        }
        return latest;
    }

    /** 覆盖指定日期的 EFFECTIVE 版本；没有时退到最近生效/被替代的版本（暂停后解除等场景）。 */
    private M4RecurringPlanEntity planCovering(String contractId, LocalDate date) {
        List<M4RecurringPlanEntity> versions = plans.selectByContract(contractId);
        for (M4RecurringPlanEntity plan : versions) {
            if ("EFFECTIVE".equals(plan.status) && !date.isBefore(plan.effectiveFrom) && date.isBefore(plan.effectiveTo)) {
                return plan;
            }
        }
        M4RecurringPlanEntity chosen = null;
        for (M4RecurringPlanEntity plan : versions) {
            if (!"EFFECTIVE".equals(plan.status) && !"SUPERSEDED".equals(plan.status)) {
                continue;
            }
            if (chosen == null || plan.versionNo > chosen.versionNo) {
                chosen = plan;
            }
        }
        return chosen;
    }
}
