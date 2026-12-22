package com.homecare.repository.dispatch;

import com.homecare.service.dispatch.OnceBillingService.OnceSettlement;

import java.util.List;
import java.util.Optional;

/** 按次结算仓储（纯 Java 接口，不依赖 Spring / MyBatis）。 */
public interface BillingStore {

    default void prepareIds() {}

    Optional<OnceSettlement> byAssignment(String assignmentId);

    Optional<OnceSettlement> byOrder(String orderId);

    Optional<OnceSettlement> bySettlementId(String settlementId);

    List<OnceSettlement> settlements();

    /** 新增或更新结算单（复核后字段一并持久化）。 */
    void save(OnceSettlement settlement);
}
