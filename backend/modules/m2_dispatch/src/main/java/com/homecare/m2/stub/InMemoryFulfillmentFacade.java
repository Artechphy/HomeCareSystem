package com.homecare.m2.stub;

import com.homecare.core.contract.visit.FulfillmentFacade;
import com.homecare.core.contract.visit.VisitTypes.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * FulfillmentFacade 的内存默认实现（M3 未提供真 Bean 时生效）。
 *
 * <p>返回无履约证据与中性历史分（averageStars=4.0 → R≈0.8，与领域默认一致），
 * 使候选排序在无 M3 数据时仍可确定性运行。M3 接入后自动让位。</p>
 */
public class InMemoryFulfillmentFacade implements FulfillmentFacade {
    private final M2MemoryState state;

    public InMemoryFulfillmentFacade(M2MemoryState state) {
        this.state = state;
    }

    @Override
    public Optional<Evidence> evidence(Key key) {
        return Optional.ofNullable(state.orders.get(key))
                .filter(o -> o.status() == State.COMPLETED)
                .map(o -> new Evidence(o, null, null, null, List.of(), null));
    }

    @Override
    public List<Evidence> contractEvidence(String contractId, LocalDate fromInclusive, LocalDate toExclusive) {
        return List.of();
    }

    @Override
    public History history(String elderId, String workerId) {
        return new History(4.0, 0, 0);
    }
}
