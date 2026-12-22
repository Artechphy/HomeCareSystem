package com.homecare.domain.fulfillment;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** 上海业务日与带 +08:00 偏移的时刻换算。 */
public final class Times {
    public static final ZoneOffset BUSINESS_OFFSET = ZoneOffset.ofHours(8);
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private Times() {}

    public static Instant at(LocalDate date, LocalTime time) {
        return OffsetDateTime.of(date, time, BUSINESS_OFFSET).toInstant();
    }

    public static OffsetDateTime business(Instant instant) {
        return instant == null ? null : instant.atOffset(BUSINESS_OFFSET);
    }

    public static OffsetDateTime business(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(BUSINESS_OFFSET);
    }

    public static OffsetDateTime now(Instant instant) {
        return business(instant);
    }
}