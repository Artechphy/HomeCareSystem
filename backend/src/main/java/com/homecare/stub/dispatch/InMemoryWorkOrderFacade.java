package com.homecare.stub.dispatch;

import com.homecare.contract.visit.WorkOrderFacade;
import com.homecare.contract.visit.VisitTypes.*;
import com.homecare.domain.dispatch.M2Exception;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * WorkOrderFacade 的内存默认实现（M3 模块未提供真 Bean 时生效）。
 *
 * <p>用 @ConditionalOnMissingBean 装配：M3 一旦提供真实 WorkOrderFacade，本实现自动让位。
 * 语义对齐 MemoryKit：建单前需来源已登记（seedSource）且双锁成立（holds），
 * 同一预约只允许一条非取消工单；退单置 CANCELLED。</p>
 */
public class InMemoryWorkOrderFacade implements WorkOrderFacade {
    private final M2MemoryState state;
    /** 数据库中已使用的最大工单序号，避免进程重启后 MO-N 复用。 */
    private final int orderSeqOffset;

    public InMemoryWorkOrderFacade(M2MemoryState state) { this(state, 0); }

    public InMemoryWorkOrderFacade(M2MemoryState state, int existingMaxOrderSequence) {
        this.state = state;
        this.orderSeqOffset = existingMaxOrderSequence;
    }

    /** 登记来源（由 DispatchService 的 assignmentSink 在建单前调用）。 */
    public void seedSource(Visit visit) {
        state.assignments.put(visit.key().visitId(), visit);
    }

    @Override
    public List<Order> createAll(List<Visit> visits) {
        List<Order> out = new ArrayList<>();
        for (Visit v : visits) {
            Order existing = state.orders.get(v.key());
            if (existing != null) {
                if (!existing.visit().equals(v)) throw new M2Exception(12005);
                out.add(existing);
                continue;
            }
            Visit source = state.assignments.get(v.key().visitId());
            if (source == null || !source.equals(v)) throw new M2Exception(12005);
            boolean duplicate = state.orders.values().stream().anyMatch(o ->
                    o.status() != State.CANCELLED
                            && o.visit().key().sourceType() == Source.RESERVATION
                            && o.visit().sourceId().equals(v.sourceId()));
            if (duplicate) throw new M2Exception(12005);
            Order order = new Order("MO-" + (orderSeqOffset + state.orders.size() + 1), v, State.PENDING_VISIT);
            state.orders.put(v.key(), order);
            state.orderToAssignment.put(order.orderId(), v.key().visitId());
            out.add(order);
        }
        return out;
    }

    @Override
    public Optional<Order> find(Key key) {
        return Optional.ofNullable(state.orders.get(key));
    }

    @Override
    public Optional<Order> byOrderId(String orderId) {
        String visitId = state.orderToAssignment.get(orderId);
        if (visitId == null) return Optional.empty();
        return state.orders.values().stream()
                .filter(o -> o.orderId().equals(orderId)).findFirst();
    }

    @Override
    public void cancel(Key key, String reason) {
        Order o = state.orders.get(key);
        if (o == null) throw new M2Exception(12002);
        if (o.status() != State.PENDING_VISIT && o.status() != State.CANCELLED) throw new M2Exception(12007);
        state.orders.put(key, new Order(o.orderId(), o.visit(), State.CANCELLED));
    }
}
