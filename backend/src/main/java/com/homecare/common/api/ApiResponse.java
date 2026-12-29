package com.homecare.common.api;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

public record ApiResponse<T>(int code, String message, T data, OffsetDateTime timestamp, String traceId) {
    public static final ZoneOffset BUSINESS_OFFSET = ZoneOffset.ofHours(8);

    public static <T> ApiResponse<T> ok(T data) {
        return of(0, "OK", data);
    }

    public static <T> ApiResponse<T> of(int code, String message, T data) {
        return new ApiResponse<>(code, message, data, OffsetDateTime.now(BUSINESS_OFFSET),
                TraceIdFilter.currentTraceId());
    }
}
