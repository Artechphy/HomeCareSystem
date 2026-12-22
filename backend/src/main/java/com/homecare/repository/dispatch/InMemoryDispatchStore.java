package com.homecare.repository.dispatch;

import com.homecare.contract.visit.VisitTypes.Visit;
import com.homecare.domain.dispatch.ReservationRecord;

import java.util.*;

/** 派单聚合仓储的内存默认实现：保持 T01~T11 领域回归可独立运行。 */
public class InMemoryDispatchStore implements DispatchStore {

    private final Map<String, ReservationRecord> reservations = new LinkedHashMap<>();
    private final Map<String, String> requestIndex = new HashMap<>(); // elder|requestId -> reservationId
    private final Map<String, String> activeOrders = new HashMap<>();  // assignmentId -> orderId

    @Override
    public Optional<ReservationRecord> findByRequest(String elderId, String requestId) {
        String id = requestIndex.get(elderId + "|" + requestId);
        return Optional.ofNullable(id == null ? null : reservations.get(id));
    }

    @Override
    public Optional<ReservationRecord> find(String reservationId) {
        return Optional.ofNullable(reservations.get(reservationId));
    }

    @Override
    public List<ReservationRecord> listByElder(String elderId) {
        return reservations.values().stream()
                .filter(r -> elderId == null || r.elderId().equals(elderId))
                .toList();
    }

    @Override
    public void save(ReservationRecord r) {
        reservations.put(r.reservationId(), r);
        requestIndex.put(r.elderId() + "|" + r.requestId(), r.reservationId());
    }

    @Override
    public void saveAssignment(Visit visit) {
        // 内存版由 assignmentSink / M2MemoryState 负责来源登记，此处无需额外落库。
    }

    @Override
    public void setActiveOrder(String assignmentId, String orderId) {
        activeOrders.put(assignmentId, orderId);
    }

    @Override
    public String activeOrderId(String assignmentId) {
        return activeOrders.get(assignmentId);
    }

    @Override
    public void removeActiveOrder(String assignmentId, String status) {
        activeOrders.remove(assignmentId);
    }

    @Override
    public List<ReservationRecord> reservations() {
        return new ArrayList<>(reservations.values());
    }
}
