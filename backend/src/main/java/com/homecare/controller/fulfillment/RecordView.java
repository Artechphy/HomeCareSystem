package com.homecare.controller.fulfillment;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.OffsetDateTime;

/** 履约凭证视图，对应 OpenAPI Record；未发生的环节省略字段。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RecordView(
        String recordId,
        String orderId,
        OffsetDateTime checkinAt,
        OffsetDateTime checkoutAt,
        Integer actualMinutes,
        String summary,
        OffsetDateTime confirmedAt,
        Integer rating,
        String comment) {
}