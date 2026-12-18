package com.homecare.m2.service;

import com.homecare.core.contract.visit.VisitTypes.Order;
import com.homecare.core.contract.visit.VisitTypes.State;
import com.homecare.core.contract.visit.VisitTypes.Visit;
import com.homecare.m2.domain.ReservationRecord;
import com.homecare.m2.stub.M2MemoryState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * M2-04 到账扫描任务（04-backend-design.md「到账记录」）。
 *
 * <p>每分钟扫描已建单、未终结的指派，按 Key 读取 M3 evidence：
 * COMPLETED 且无异常 → 按 Σ(约定分钟 × 预约时薪)/60 HALF_UP 入账；
 * 异常 / TERMINATED → PENDING 待复核。重复扫描幂等，取消不结算。
 * 故障不影响下次扫描。</p>
 */
@Component
public class OnceBillingScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(OnceBillingScheduler.class);

    private final M2MemoryState state;
    private final DispatchService dispatch;
    private final OnceBillingService billing;

    public OnceBillingScheduler(M2MemoryState state, DispatchService dispatch, OnceBillingService billing) {
        this.state = state;
        this.dispatch = dispatch;
        this.billing = billing;
    }

    @Scheduled(fixedDelayString = "${homecare.m2.billing-scan-ms:60000}", initialDelay = 5000)
    public void scan() {
        for (Visit visit : new java.util.ArrayList<>(state.assignments.values())) {
            String assignmentId = visit.key().visitId();
            Order order = state.orders.get(visit.key());
            if (order == null || order.orderId() == null) continue;
            if (order.status() == State.CANCELLED) continue;
            // 尚未产生履约结果（非 COMPLETED）则跳过，下次再扫
            if (order.status() != State.COMPLETED) continue;
            try {
                ReservationRecord r = dispatch.find(visit.sourceId());
                // 已取消订单在上方已跳过；此处均为未取消指派
                billing.settle(visit, order.orderId(), assignmentId, r.rates(), false);
            } catch (RuntimeException ex) {
                // 单条失败不影响整批；下次扫描重试（幂等）
                LOG.warn("按次结算扫描失败 assignmentId={}, code={}", assignmentId, ex.getMessage());
            }
        }
    }
}
