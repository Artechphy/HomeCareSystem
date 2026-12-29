package com.homecare.domain.fulfillment;

/** 平台对未决异常的裁决结论，与 m3_exception.decision 约束一致。 */
public enum ReviewDecision {
    TO_CONFIRM,
    TERMINATE
}