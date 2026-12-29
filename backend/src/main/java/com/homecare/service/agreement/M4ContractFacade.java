package com.homecare.service.agreement;

import com.homecare.contract.visit.ContractFacade;
import com.homecare.contract.visit.VisitTypes.ContractSummary;
import com.homecare.contract.visit.VisitTypes.Item;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.contract.visit.VisitTypes.Window;
import com.homecare.domain.agreement.PlanTerms;
import com.homecare.entity.agreement.M4OccurrenceEntity;
import com.homecare.entity.agreement.M4RecurringPlanEntity;
import com.homecare.entity.agreement.M4ServiceContractEntity;
import com.homecare.mapper.agreement.ChangeMapper;
import com.homecare.mapper.agreement.ContractMapper;
import com.homecare.mapper.agreement.OccurrenceMapper;
import com.homecare.mapper.agreement.PlanMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * M4 对 M3 提供的来源契约（ContractFacade）：
 * occurrence(visitId) 读取本事务内刚写入的发生项并还原为与建单请求完全一致的 Visit，
 * 仅授权 EFFECTIVE 版本或已获双方同意的 SIGN/AMEND/RESUME 预生效版本；contract(contractId) 返回合同摘要。
 */
@Component
public class M4ContractFacade implements ContractFacade {

    private final ContractMapper contracts;
    private final PlanMapper plans;
    private final ChangeMapper changes;
    private final OccurrenceMapper occurrences;
    private final TermsValidator termsValidator;

    public M4ContractFacade(ContractMapper contracts, PlanMapper plans, ChangeMapper changes,
                            OccurrenceMapper occurrences, TermsValidator termsValidator) {
        this.contracts = contracts;
        this.plans = plans;
        this.changes = changes;
        this.occurrences = occurrences;
        this.termsValidator = termsValidator;
    }

    @Override
    public Optional<Visit> occurrence(String visitId) {
        if (visitId == null || visitId.isBlank()) {
            return Optional.empty();
        }
        M4OccurrenceEntity occurrence = occurrences.selectByVisitId(visitId);
        if (occurrence == null || !"SCHEDULED".equals(occurrence.status)) {
            return Optional.empty();
        }
        M4RecurringPlanEntity plan = plans.selectByPlanId(occurrence.planId);
        M4ServiceContractEntity contract = contracts.selectByContractId(occurrence.contractId);
        if (plan == null || contract == null) {
            return Optional.empty();
        }
        boolean authorized = "EFFECTIVE".equals(plan.status)
                || ("PROPOSED".equals(plan.status)
                && changes.countDoubleApproved(contract.contractId, plan.planId,
                contract.elderId, contract.workerId) > 0);
        if (!authorized) {
            return Optional.empty();
        }
        PlanTerms terms = termsValidator.loadTerms(plan);
        List<Item> items = terms.items();
        Visit visit = new Visit(
                new Key(Source.CONTRACT, occurrence.visitId),
                contract.contractId,
                plan.planId,
                contract.elderId,
                contract.workerId,
                new Window(occurrence.serviceDate, plan.startTime, plan.endTime),
                items);
        return Optional.of(visit);
    }

    @Override
    public Optional<ContractSummary> contract(String contractId) {
        if (contractId == null || contractId.isBlank()) {
            return Optional.empty();
        }
        M4ServiceContractEntity contract = contracts.selectByContractId(contractId);
        if (contract == null) {
            return Optional.empty();
        }
        return Optional.of(new ContractSummary(contract.contractId, contract.elderId, contract.workerId,
                contract.status, contract.startDate, contract.endDate));
    }
}
