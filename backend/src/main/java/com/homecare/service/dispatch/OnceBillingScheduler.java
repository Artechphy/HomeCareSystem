package com.homecare.service.dispatch;

import com.homecare.contract.visit.FulfillmentFacade;
import com.homecare.contract.visit.VisitTypes.Key;
import com.homecare.contract.visit.VisitTypes.Source;
import com.homecare.contract.visit.VisitTypes.State;
import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.domain.dispatch.ReservationRecord;
import com.homecare.repository.dispatch.JdbcM2Store;
import com.homecare.entity.dispatch.AssignmentEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * M2-04 到账扫描任务（04-backend-design.md「到账记录」）。
 *
 * <p>每分钟扫描已建单、未终结的指派，按 Key 读取 M3 evidence：
 * COMPLETED 且无异常 → 按 Σ(约定分钟 × 预约时薪)/60 HALF_UP 入账；
 * 异常 / TERMINATED → PENDING 待复核。重复扫描幂等，取消不结算。
 * 写账与回写 FINISHED 同事务；故障不影响下次扫描。</p>
 */
@Component
public class OnceBillingScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(OnceBillingScheduler.class);

    private final JdbcM2Store store;
    private final FulfillmentFacade fulfillment;
    private final DispatchService dispatch;
    private final OnceBillingService billing;
    private final TransactionTemplate tx;
    private final boolean schedulerEnabled;

    public OnceBillingScheduler(JdbcM2Store store, FulfillmentFacade fulfillment, DispatchService dispatch,
                                OnceBillingService billing, PlatformTransactionManager txManager,
                                @Value("${homecare.m2.scheduler-enabled:false}") boolean schedulerEnabled) {
        this.store = store;
        this.fulfillment = fulfillment;
        this.dispatch = dispatch;
        this.billing = billing;
        this.tx = new TransactionTemplate(txManager);
        this.schedulerEnabled = schedulerEnabled;
    }

    @Scheduled(fixedDelayString = "${homecare.m2.billing-scan-ms:60000}", initialDelay = 5000)
    public void scheduledScan() {
        if (!schedulerEnabled) return;
        scan();
    }

    public void scan() {
        for (AssignmentEntity assignment : store.settlementCandidates()) {
            String assignmentId = assignment.assignmentId;
            try {
                var evidence = fulfillment.evidence(new Key(Source.RESERVATION, assignmentId));
                if (evidence.isEmpty()) continue;
                State status = evidence.get().order().status();
                if (status != State.COMPLETED && status != State.TERMINATED) continue;
                Visit visit = evidence.get().order().visit();
                tx.executeWithoutResult(txStatus -> {
                    ReservationRecord reservation = dispatch.find(assignment.reservationId);
                    billing.settle(visit, assignment.orderId, assignmentId, reservation.rates(), false);
                    store.markFinished(assignment.reservationId, assignmentId);
                });
            } catch (RuntimeException ex) {
                // 单条失败不影响整批；下次扫描重试（幂等）
                LOG.warn("按次结算扫描失败 assignmentId={}, code={}", assignmentId, ex.getMessage());
            }
        }
    }
}
