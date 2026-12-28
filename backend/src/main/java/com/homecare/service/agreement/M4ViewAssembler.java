package com.homecare.service.agreement;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.homecare.domain.agreement.Money;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.domain.agreement.Times;
import com.homecare.entity.agreement.M4AdjustmentEntity;
import com.homecare.entity.agreement.M4ChangeEntity;
import com.homecare.entity.agreement.M4ConfirmationEntity;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import com.homecare.entity.agreement.M4PeriodSettlementEntity;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import com.homecare.mapper.agreement.AdjustmentMapper;
import com.homecare.mapper.agreement.ChangeMapper;
import com.homecare.mapper.agreement.ConfirmationMapper;
import com.homecare.mapper.agreement.ContractMapper;
import com.homecare.mapper.agreement.PlanMapper;
import com.homecare.mapper.agreement.SettlementMapper;
import com.homecare.controller.agreement.M4Views;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * M4 视图装配：实体 → OpenAPI 视图，统一金额 JSON 表示（去尾零）、时刻换算为 +08:00，
 * 以及“当前条款按生效区间读取”和“合同展示状态按已批准请求投影”。
 */
@Component
public class M4ViewAssembler {

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final ConfirmationMapper confirmations;
    private final AdjustmentMapper adjustments;
    private final SettlementMapper settlements;
    private final TermsValidator termsValidator;
    private final ObjectMapper json;
    private final Clock clock;

    public M4ViewAssembler(ContractMapper contracts, PlanMapper plans, ChangeMapper changes,
                           ConfirmationMapper confirmations, AdjustmentMapper adjustments,
                           SettlementMapper settlements, TermsValidator termsValidator,
                           ObjectMapper json, Clock clock) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.confirmations = confirmations;
        this.adjustments = adjustments;
        this.settlements = settlements;
        this.termsValidator = termsValidator;
        this.json = json;
        this.clock = clock;
    }

    public M4Views.TermsView termsView(PlanTerms terms) {
        if (terms == null) {
            return null;
        }
        List<M4Views.ItemView> items = terms.items().stream()
                .map(item -> new M4Views.ItemView(item.serviceId(), item.minutes()))
                .toList();
        return new M4Views.TermsView(terms.frequency(), terms.weekdays(), terms.monthDay(),
                terms.startTime(), terms.endTime(), items, Money.json(terms.monthlySalary()));
    }

    /** 读取某个条款版本的完整条款；版本不存在时返回 null。 */
    public PlanTerms termsOfPlan(String planId) {
        if (planId == null) {
            return null;
        }
        M4RecurringPlanEntity plan = plans.selectByPlanId(planId);
        return plan == null ? null : termsValidator.loadTerms(plan);
    }

    /**
     * 当前条款版本：优先今日生效的 EFFECTIVE 版本；否则取生效日不晚于今日的最高已生效/被替代版本；
     * 其次取最近的未来生效版本；再退到待确认的 PROPOSED 版本或最新版本。
     */
    public M4RecurringPlanEntity currentPlan(M4ServiceContractEntity contract) {
        List<M4RecurringPlanEntity> versions = plans.selectByContract(contract.contractId);
        if (versions.isEmpty()) {
            return null;
        }
        LocalDate today = Times.today(clock);
        for (M4RecurringPlanEntity plan : versions) {
            if ("EFFECTIVE".equals(plan.status) && !today.isBefore(plan.effectiveFrom) && today.isBefore(plan.effectiveTo)) {
                return plan;
            }
        }
        M4RecurringPlanEntity latestBefore = null;
        for (M4RecurringPlanEntity plan : versions) {
            if (("EFFECTIVE".equals(plan.status) || "SUPERSEDED".equals(plan.status))
                    && !plan.effectiveFrom.isAfter(today)) {
                if (latestBefore == null || plan.versionNo > latestBefore.versionNo) {
                    latestBefore = plan;
                }
            }
        }
        if (latestBefore != null) {
            return latestBefore;
        }
        M4RecurringPlanEntity next = null;
        for (M4RecurringPlanEntity plan : versions) {
            if ("EFFECTIVE".equals(plan.status) && plan.effectiveFrom.isAfter(today)) {
                if (next == null || plan.effectiveFrom.isBefore(next.effectiveFrom)) {
                    next = plan;
                }
            }
        }
        if (next != null) {
            return next;
        }
        for (M4RecurringPlanEntity plan : versions) {
            if ("PROPOSED".equals(plan.status)) {
                return plan;
            }
        }
        return versions.get(versions.size() - 1);
    }

    /**
     * 对外展示的合同状态：存储状态 + 已过止日的到期投影 + 已批准但尚未落地（无 SYSTEM 行）且生效日已到的
     * 生命周期变动投影；不改写数据库，真正落地由每日任务或下一次写入完成。
     */
    public String displayStatus(M4ServiceContractEntity contract) {
        String status = contract.status;
        LocalDate today = Times.today(clock);
        if (("ACTIVE".equals(status) || "PAUSED".equals(status)) && contract.endDate.isBefore(today)) {
            return "EXPIRED";
        }
        if ("ACTIVE".equals(status) || "PAUSED".equals(status)) {
            for (M4ChangeEntity change : changes.selectAcceptedLifecycle(contract.contractId)) {
                if (change.effectiveDate.isAfter(today)) {
                    break;
                }
                if (confirmations.selectOne(change.changeId, "SYSTEM") != null) {
                    continue;
                }
                status = switch (change.kind) {
                    case "PAUSE" -> "PAUSED";
                    case "RESUME" -> "ACTIVE";
                    case "TERMINATE" -> "TERMINATED";
                    default -> status;
                };
            }
        }
        return status;
    }

    public M4Views.ContractView contractView(M4ServiceContractEntity contract) {
        M4RecurringPlanEntity plan = currentPlan(contract);
        M4ChangeEntity pending = changes.selectPendingByContract(contract.contractId);
        return new M4Views.ContractView(
                contract.contractId,
                displayStatus(contract),
                contract.startDate,
                contract.endDate,
                plan == null ? null : plan.planId,
                plan == null ? null : plan.versionNo,
                plan == null ? null : termsView(termsValidator.loadTerms(plan)),
                pending == null ? null : pending.changeId,
                contract.elderId,
                contract.workerId);
    }

    public M4Views.ChangeView changeView(M4ChangeEntity change) {
        List<M4Views.VoteView> votes = confirmations.selectByChange(change.changeId).stream()
                .map(this::voteView)
                .toList();
        return new M4Views.ChangeView(
                change.changeId,
                change.contractId,
                change.kind,
                change.planId,
                change.proposerId,
                change.status,
                change.effectiveDate,
                change.reason,
                termsView(termsOfPlan(change.planId)),
                votes);
    }

    private M4Views.VoteView voteView(M4ConfirmationEntity confirmation) {
        return new M4Views.VoteView(confirmation.actorId, Boolean.TRUE.equals(confirmation.approved),
                Times.offset(confirmation.createdAt));
    }

    public M4Views.OccurrenceView occurrenceView(M4OccurrenceEntity occurrence) {
        return new M4Views.OccurrenceView(occurrence.visitId, occurrence.planId, occurrence.serviceDate,
                occurrence.status, occurrence.orderId);
    }

    public M4Views.PayrollView payrollView(M4PeriodSettlementEntity settlement) {
        List<M4Views.DeltaView> differences = parseDeltas(settlement.differences);
        List<M4Views.AdjustmentView> adjustmentViews = adjustments.selectBySettlement(settlement.settlementId).stream()
                .map(this::adjustmentView)
                .toList();
        M4Views.BillView bill = new M4Views.BillView(
                settlement.settlementId,
                "CONTRACT_PERIOD",
                settlement.contractId,
                settlement.elderId,
                settlement.workerId,
                settlement.periodLabel,
                Money.json(settlement.amount),
                settlement.status,
                Times.offset(settlement.createdAt));
        return new M4Views.PayrollView(bill, settlement.periodStart, settlement.periodEnd,
                Money.json(settlement.baseAmount), differences, adjustmentViews);
    }

    private M4Views.AdjustmentView adjustmentView(M4AdjustmentEntity entity) {
        return new M4Views.AdjustmentView(entity.reviewerId, Money.json(entity.oldAmount),
                Money.json(entity.newAmount), entity.reason, Times.offset(entity.createdAt));
    }

    /** 解析 differences jsonb；空值或非法内容视为空数组（写入路径保证始终是合法 Delta 数组）。 */
    public List<M4Views.DeltaView> parseDeltas(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        try {
            List<M4Views.DeltaView> parsed = json.readValue(stored, new TypeReference<List<M4Views.DeltaView>>() { });
            return parsed == null ? List.of() : new ArrayList<>(parsed);
        } catch (Exception malformed) {
            return List.of();
        }
    }

    public String writeDeltas(List<M4Views.DeltaView> differences) {
        try {
            return json.writeValueAsString(differences == null ? List.of() : differences);
        } catch (Exception failure) {
            throw new IllegalStateException("无法序列化薪资差异", failure);
        }
    }

    /** 金额 JSON 视图：空值安全。 */
    public BigDecimal jsonMoney(BigDecimal raw) {
        return Money.json(raw);
    }
}
