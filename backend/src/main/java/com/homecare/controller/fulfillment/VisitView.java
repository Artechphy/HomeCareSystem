package com.homecare.controller.fulfillment;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.homecare.contract.visit.VisitTypes;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** 工单视图，对应 OpenAPI Visit。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VisitView(
        String orderId,
        VisitTypes.Source sourceType,
        String sourceId,
        String visitId,
        String planId,
        VisitTypes.State status,
        List<ItemView> items,
        String elderId,
        String workerId,
        LocalDate serviceDate,
        @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @JsonFormat(pattern = "HH:mm") LocalTime endTime) {

    public record ItemView(String serviceId, int minutes, String serviceName) {}
}