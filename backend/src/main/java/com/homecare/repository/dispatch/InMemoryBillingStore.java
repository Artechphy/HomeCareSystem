package com.homecare.repository.dispatch;

import com.homecare.service.dispatch.OnceBillingService.OnceSettlement;

import java.util.*;

/** 按次结算仓储的内存默认实现：保持 T01~T11 领域回归可独立运行。 */
public class InMemoryBillingStore implements BillingStore {

    private final Map<String, OnceSettlement> byAssignment = new LinkedHashMap<>();
    private final Map<String, OnceSettlement> byOrder = new HashMap<>();

    @Override
    public Optional<OnceSettlement> byAssignment(String assignmentId) {
        return Optional.ofNullable(byAssignment.get(assignmentId));
    }

    @Override
    public Optional<OnceSettlement> byOrder(String orderId) {
        return Optional.ofNullable(byOrder.get(orderId));
    }

    @Override
    public Optional<OnceSettlement> bySettlementId(String settlementId) {
        return byAssignment.values().stream()
                .filter(s -> s.settlementId().equals(settlementId)).findFirst();
    }

    @Override
    public List<OnceSettlement> settlements() {
        return new ArrayList<>(byAssignment.values());
    }

    @Override
    public void save(OnceSettlement s) {
        byAssignment.put(s.assignmentId(), s);
        byOrder.put(s.orderId(), s);
    }
}
