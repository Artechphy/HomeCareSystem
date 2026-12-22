package com.homecare.m3.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.homecare.m3.domain.CaseKind;
import com.homecare.m3.domain.ReviewDecision;

import java.time.OffsetDateTime;

/** 异常事件视图，对应 OpenAPI Case；未裁决时省略裁决字段。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CaseView(
        String caseId,
        String orderId,
        CaseKind kind,
        String reason,
        String reportedBy,
        OffsetDateTime createdAt,
        ReviewDecision decision,
        String reviewerId,
        String reviewNote,
        OffsetDateTime reviewedAt) {
}