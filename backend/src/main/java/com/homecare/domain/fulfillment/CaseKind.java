package com.homecare.domain.fulfillment;

/** 异常事件类别，与 m3_exception.kind 约束及 OpenAPI CaseKind 一致。 */
public enum CaseKind {
    LATE,
    ABSENT,
    MISSED,
    OVERTIME,
    INCOMPLETE,
    DISPUTE
}