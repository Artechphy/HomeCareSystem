package com.homecare.controller.fulfillment;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.homecare.contract.visit.VisitTypes;

import java.time.OffsetDateTime;

/** 状态审计视图，对应 OpenAPI Audit；初始事件无 fromStatus。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditView(
        VisitTypes.State fromStatus,
        VisitTypes.State toStatus,
        String actorId,
        String reason,
        OffsetDateTime createdAt) {
}