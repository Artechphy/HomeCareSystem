package com.homecare.service.agreement;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.visit.VisitTypes.Evidence;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.domain.agreement.Times;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import com.homecare.mapper.agreement.ChangeMapper;
import com.homecare.mapper.agreement.ContractMapper;
import com.homecare.mapper.agreement.OccurrenceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * M4 每日维护（上海业务日）：
 * 1) 落地已批准且到期的暂停/恢复/解除；
 * 2) 到期合同标记 EXPIRED（不覆盖提前解除）；
 * 3) 按发生项查询 M3 凭证，完成或终止标 FINISHED（实际结果以 Evidence 为准）；
 * 4) 为合同创建当月 PENDING 计划账单，并在每月 1 日核算上一个自然月。
 */
@Service
public class MaintenanceService {
    private static final Logger log = LoggerFactory.getLogger(MaintenanceService.class);

    private final ContractMapper contracts;
    private final ChangeMapper changes;
    private final OccurrenceMapper occurrences;
    private final FulfillmentFacade fulfillment;
    private final ActivationService activation;
    private final PayrollService payroll;
    private final Clock clock;

    public MaintenanceService(ContractMapper contracts, ChangeMapper changes, OccurrenceMapper occurrences,
                              FulfillmentFacade fulfillment, ActivationService activation,
                              PayrollService payroll, Clock clock) {
        this.contracts = contracts;
        this.changes = changes;
        this.occurrences = occurrences;
        this.fulfillment = fulfillment;
        this.activation = activation;
        this.payroll = payroll;
        this.clock = clock;
    }

    /** 幂等：可重复执行，每次只处理尚未落地的到期事项。 */
    public void runDaily() {
        LocalDate today = Times.today(clock);

        for (String contractId : changes.selectDueLifecycleContractIds(today)) {
            try {
                activation.catchUpContract(contractId);
            } catch (RuntimeException failure) {
                log.warn("M4 生命周期变动落地失败 contractId={} cause={}", contractId, failure.getClass().getSimpleName());
            }
        }

        contracts.expireDue(today);
        markFinishedOccurrences();

        LocalDate monthStart = today.withDayOfMonth(1);
        List<M4ServiceContractEntity> alive = contracts.selectList(new QueryWrapper<M4ServiceContractEntity>()
                .in("status", List.of("ACTIVE", "PAUSED", "TERMINATED", "EXPIRED")));
        for (M4ServiceContractEntity contract : alive) {
            try {
                payroll.ensureMonthlySettlement(contract.contractId, monthStart);
            } catch (RuntimeException failure) {
                log.warn("M4 当月计划账单生成失败 contractId={} cause={}", contract.contractId,
                        failure.getClass().getSimpleName());
            }
            if (today.getDayOfMonth() == 1) {
                payroll.closeMonthQuietly(contract.contractId, today.minusMonths(1));
            }
        }
    }

    /** 已建单的发生项回填完成/终止状态：COMPLETED 或 TERMINATED 的工单对应发生项标 FINISHED。 */
    public int markFinishedOccurrences() {
        int updated = 0;
        for (M4OccurrenceEntity occurrence : occurrences.selectScheduledWithOrder()) {
            Optional<Evidence> evidence = fulfillment.evidence(new Key(Source.CONTRACT, occurrence.visitId));
            if (evidence.isEmpty() || evidence.get().order() == null) {
                continue;
            }
            State state = evidence.get().order().status();
            if (state == State.COMPLETED || state == State.TERMINATED) {
                occurrences.updateStatus(occurrence.visitId, "FINISHED");
                updated++;
            }
        }
        return updated;
    }
}
