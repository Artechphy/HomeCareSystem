package com.homecare.service.agreement;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homecare.common.api.BusinessException;
import com.homecare.common.api.ErrorCode;
import com.homecare.common.api.PageResult;
import com.homecare.auth.RoleCode;
import com.homecare.auth.UserPrincipal;
import com.homecare.auth.UserStatus;
import com.homecare.contract.M1PlatformFacade;
import com.homecare.contract.UserSummaryDto;
import com.homecare.contract.visit.TimeResourceFacade;
import com.homecare.contract.visit.VisitTypes.Conflict;
import com.homecare.contract.visit.VisitTypes.Item;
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
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * M4-01/M4-02 签约协商：只读试排、发起签约或续约（提交即记录发起人同意）、合同与排期查询、变更历史。
 * 按 (initiatorId, requestId) 幂等；双方身份由登录上下文与对方 ID 推导，条款校验后写入 PROPOSED 版本。
 */
@Service
public class AgreementService {

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final ConfirmationMapper confirmations;
    private final OccurrenceMapper occurrences;
    private final TermsValidator termsValidator;
    private final ScheduleExpander expander;
    private final M1PlatformFacade platform;
    private final TimeResourceFacade timeResource;
    private final M4ViewAssembler assembler;
    private final Clock clock;

    public AgreementService(ContractMapper contracts, PlanMapper plans,
                            ChangeMapper changes, ConfirmationMapper confirmations, OccurrenceMapper occurrences,
                            TermsValidator termsValidator, ScheduleExpander expander, M1PlatformFacade platform,
                            TimeResourceFacade timeResource, M4ViewAssembler assembler, Clock clock) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.confirmations = confirmations;
        this.occurrences = occurrences;
        this.termsValidator = termsValidator;
        this.expander = expander;
        this.platform = platform;
        this.timeResource = timeResource;
        this.assembler = assembler;
        this.clock = clock;
    }

    /** 校验后的签约上下文。 */
    public record ProposalContext(String elderId, String workerId, String requestId, LocalDate startDate,
                                  LocalDate endDate, PlanTerms terms, String renewedFrom) { }

    // ------------------------------------------------------------------ 预览与发起

    /** 签约前只读试排：不写库、不加锁，返回全期窗口、跳过的短月与冲突日期。 */
    @Transactional(readOnly = true)
    public M4Views.ScheduleView preview(UserPrincipal principal, M4Requests.ProposalInput input) {
        ProposalContext context = resolve(principal, input);
        ScheduleExpander.Expansion expansion = expander.expand(context.terms(), context.startDate(),
                context.endDate().plusDays(1));
        if (expansion.dates().isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("所选周期在合同期内没有任何可执行日期");
        }
        String seed = "PREVIEW|" + principal.userId() + "|" + context.requestId() + "|" + context.startDate();
        OffsetDateTime now = Times.now(clock);
        List<Visit> visits = new ArrayList<>();
        Map<LocalDate, String> conflicts = new TreeMap<>();
        for (LocalDate day : expansion.dates()) {
            if (!day.atTime(context.terms().startTime()).atOffset(Times.OFFSET).isAfter(now)) {
                conflicts.putIfAbsent(day, "服务时段已开始");
            }
            visits.add(previewVisit(seed, day, context));
        }
        for (Conflict conflict : timeResource.check(visits)) {
            if (conflict.date() != null) {
                conflicts.putIfAbsent(conflict.date(), genericReason(conflict));
            }
        }
        List<M4Views.WindowView> windows = expansion.dates().stream()
                .map(day -> new M4Views.WindowView(day, context.terms().startTime(), context.terms().endTime()))
                .toList();
        List<M4Views.CollisionView> conflictViews = conflicts.entrySet().stream()
                .map(entry -> new M4Views.CollisionView(entry.getKey(), entry.getValue()))
                .toList();
        return new M4Views.ScheduleView(windows, expansion.skippedMonths(), conflictViews);
    }

    /** 发起签约或续约：写入合同（PENDING_CONFIRM）、PROPOSED 条款版本、SIGN 请求与发起人同意票。 */
    @Transactional(rollbackFor = Exception.class)
    public M4Views.ContractView propose(UserPrincipal principal, M4Requests.ProposalInput input) {
        if (principal == null || (principal.role() != RoleCode.ELDER && principal.role() != RoleCode.WORKER)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (input != null && input.requestId() != null && !input.requestId().isBlank()) {
            M4ServiceContractEntity replay = contracts.selectByRequest(principal.userId(), input.requestId().trim());
            if (replay != null) {
                return assembler.contractView(replay);
            }
        }
        ProposalContext context = resolve(principal, input);
        ScheduleExpander.Expansion expansion = expander.expand(context.terms(), context.startDate(),
                context.endDate().plusDays(1));
        if (expansion.dates().isEmpty()) {
            throw M4Error.INVALID_TERMS.exception("所选周期在合同期内没有任何可执行日期");
        }
        OffsetDateTime now = Times.now(clock);

        M4ServiceContractEntity contract = new M4ServiceContractEntity();
        contract.contractId = Ids.contractId();
        contract.elderId = context.elderId();
        contract.workerId = context.workerId();
        contract.initiatorId = principal.userId();
        contract.requestId = context.requestId();
        contract.status = "PENDING_CONFIRM";
        contract.startDate = context.startDate();
        contract.endDate = context.endDate();
        contract.renewedFrom = context.renewedFrom();
        contract.createdAt = now;
        try {
            contracts.insertContract(contract);
        } catch (DataIntegrityViolationException duplicate) {
            throw M4Error.STATE_CONFLICT.exception("重复的签约请求键，请刷新后核对当前合同");
        }

        M4RecurringPlanEntity plan = buildPlan(contract.contractId, 1, context.terms(), context.startDate(),
                context.endDate().plusDays(1));
        plan.status = "PROPOSED";
        plans.insertPlan(plan);
        termsValidator.insertRules(plan.planId, context.terms());

        M4ChangeEntity change = new M4ChangeEntity();
        change.changeId = Ids.changeId();
        change.contractId = contract.contractId;
        change.planId = plan.planId;
        change.kind = "SIGN";
        change.effectiveDate = context.startDate();
        change.proposerId = principal.userId();
        change.reason = context.renewedFrom() != null ? "续约" : "签约";
        change.status = "PENDING";
        change.createdAt = now;
        changes.insertChange(change);

        M4ConfirmationEntity vote = new M4ConfirmationEntity();
        vote.changeId = change.changeId;
        vote.actorId = principal.userId();
        vote.approved = true;
        vote.createdAt = now;
        confirmations.insertConfirmation(vote);

        return assembler.contractView(contract);
    }

    // ------------------------------------------------------------------ 查询

    @Transactional(readOnly = true)
    public PageResult<M4Views.ContractView> listContracts(UserPrincipal principal, String status, int page, int pageSize) {
        QueryWrapper<M4ServiceContractEntity> query = new QueryWrapper<>();
        if (status != null && !status.isBlank()) {
            query.eq("status", status.trim());
        }
        switch (principal.role()) {
            case ELDER -> query.eq("elder_id", principal.userId());
            case WORKER -> query.eq("worker_id", principal.userId());
            case ADMIN -> { }
        }
        query.orderByDesc("created_at").orderByDesc("contract_id");
        Page<M4ServiceContractEntity> result = contracts.selectPage(new Page<>(page, pageSize), query);
        List<M4Views.ContractView> items = result.getRecords().stream().map(assembler::contractView).toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional(readOnly = true)
    public M4Views.ContractView getContract(UserPrincipal principal, String contractId) {
        M4ServiceContractEntity contract = requireContract(contractId);
        M4Access.requireVisible(principal, contract);
        return assembler.contractView(contract);
    }

    @Transactional(readOnly = true)
    public PageResult<M4Views.OccurrenceView> listOccurrences(UserPrincipal principal, String contractId,
                                                               LocalDate serviceDate, int page, int pageSize) {
        M4ServiceContractEntity contract = requireContract(contractId);
        M4Access.requireVisible(principal, contract);
        QueryWrapper<M4OccurrenceEntity> query = new QueryWrapper<>();
        query.eq("contract_id", contract.contractId);
        if (serviceDate != null) {
            query.eq("service_date", serviceDate);
        }
        query.orderByAsc("service_date").orderByAsc("visit_id");
        Page<M4OccurrenceEntity> result = occurrences.selectPage(new Page<>(page, pageSize), query);
        List<M4Views.OccurrenceView> items = result.getRecords().stream().map(assembler::occurrenceView).toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional(readOnly = true)
    public List<M4Views.ChangeView> listChanges(UserPrincipal principal, String contractId) {
        M4ServiceContractEntity contract = requireContract(contractId);
        M4Access.requireVisible(principal, contract);
        return changes.selectByContract(contract.contractId).stream().map(assembler::changeView).toList();
    }

    // ------------------------------------------------------------------ 内部校验

    private M4ServiceContractEntity requireContract(String contractId) {
        if (contractId == null || contractId.isBlank()) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        M4ServiceContractEntity contract = contracts.selectByContractId(contractId);
        if (contract == null) {
            throw M4Error.CONTRACT_NOT_FOUND.exception("合同不存在");
        }
        return contract;
    }

    /** 校验提案、推导合同双方、核对对方账号/技能/服务，并校验续约约束。 */
    public ProposalContext resolve(UserPrincipal principal, M4Requests.ProposalInput input) {
        if (principal == null || (principal.role() != RoleCode.ELDER && principal.role() != RoleCode.WORKER)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (input == null) {
            throw M4Error.INVALID_TERMS.exception("缺少提案内容");
        }
        String counterpartyId = input.counterpartyId() == null ? null : input.counterpartyId().trim();
        String requestId = input.requestId() == null ? null : input.requestId().trim();
        if (counterpartyId == null || counterpartyId.isEmpty() || counterpartyId.length() > 32) {
            throw M4Error.INVALID_TERMS.exception("对方账号必填且不超过 32 字符");
        }
        if (requestId == null || requestId.isEmpty() || requestId.length() > 32) {
            throw M4Error.INVALID_TERMS.exception("requestId 必填且不超过 32 字符");
        }
        LocalDate startDate = input.startDate();
        LocalDate endDate = input.endDate();
        if (startDate == null || endDate == null) {
            throw M4Error.INVALID_TERMS.exception("合同起止日期必填");
        }
        if (endDate.isBefore(startDate)) {
            throw M4Error.INVALID_TERMS.exception("合同止日不得早于起日");
        }
        if (startDate.isBefore(Times.today(clock))) {
            throw M4Error.INVALID_TERMS.exception("合同首日不得早于今天");
        }
        PlanTerms terms = termsValidator.validate(input.terms());

        String elderId;
        String workerId;
        if (principal.role() == RoleCode.ELDER) {
            elderId = principal.userId();
            workerId = counterpartyId;
            if (elderId.equals(workerId)) {
                throw M4Error.INVALID_TERMS.exception("合同双方不能是同一账号");
            }
            requireCounterparty(workerId, RoleCode.WORKER);
        } else {
            workerId = principal.userId();
            elderId = counterpartyId;
            if (elderId.equals(workerId)) {
                throw M4Error.INVALID_TERMS.exception("合同双方不能是同一账号");
            }
            requireCounterparty(elderId, RoleCode.ELDER);
        }
        termsValidator.validateCatalogAndSkills(platform, workerId, terms);

        String renewedFrom = input.renewedFrom() == null || input.renewedFrom().isBlank()
                ? null : input.renewedFrom().trim();
        if (renewedFrom != null) {
            M4ServiceContractEntity original = contracts.selectByContractId(renewedFrom);
            if (original == null) {
                throw M4Error.CONTRACT_NOT_FOUND.exception("续约引用的原合同不存在");
            }
            if (!original.elderId.equals(elderId) || !original.workerId.equals(workerId)) {
                throw M4Error.STATE_CONFLICT.exception("续约须保持原合同的老人与劳务双方");
            }
            if ("PENDING_CONFIRM".equals(original.status) || "REJECTED".equals(original.status)) {
                throw M4Error.STATE_CONFLICT.exception("原合同尚未生效或已拒绝，不能续约");
            }
            if (!startDate.isAfter(original.endDate)) {
                throw M4Error.INVALID_TERMS.exception("续约开始日期须晚于原合同截止日");
            }
        }
        return new ProposalContext(elderId, workerId, requestId, startDate, endDate, terms, renewedFrom);
    }

    private void requireCounterparty(String userId, RoleCode expected) {
        UserSummaryDto counterparty = platform.findUserById(userId)
                .orElseThrow(() -> M4Error.INVALID_TERMS.exception("对方账号不存在"));
        if (counterparty.role() != expected) {
            throw M4Error.INVALID_TERMS.exception("对方账号角色不符：须为 " + expected);
        }
        if (counterparty.status() != UserStatus.ACTIVE) {
            throw M4Error.INVALID_TERMS.exception("对方账号已暂停");
        }
    }

    private M4RecurringPlanEntity buildPlan(String contractId, int versionNo, PlanTerms terms,
                                            LocalDate effectiveFrom, LocalDate effectiveTo) {
        M4RecurringPlanEntity plan = new M4RecurringPlanEntity();
        plan.planId = Ids.planId();
        plan.contractId = contractId;
        plan.versionNo = versionNo;
        plan.frequency = terms.frequency();
        plan.monthDay = terms.monthDay();
        plan.startTime = terms.startTime();
        plan.endTime = terms.endTime();
        plan.effectiveFrom = effectiveFrom;
        plan.effectiveTo = effectiveTo;
        plan.monthlySalary = terms.monthlySalary();
        return plan;
    }

    private Visit previewVisit(String seed, LocalDate day, ProposalContext context) {
        String visitId = Ids.previewVisitId(seed, day);
        return new Visit(new Key(Source.CONTRACT, visitId), "PREVIEW", "PREVIEW",
                context.elderId(), context.workerId(),
                new Window(day, context.terms().startTime(), context.terms().endTime()),
                context.terms().items());
    }

    static String genericReason(Conflict conflict) {
        String reason = conflict.reason() == null ? "" : conflict.reason();
        return switch (reason) {
            case "发生项已释放不可复活" -> "时间资源冲突（已释放）";
            case "发生项内容变化", "时间冲突" -> "时间资源冲突";
            default -> reason.isBlank() ? "时间资源冲突" : reason;
        };
    }
}
