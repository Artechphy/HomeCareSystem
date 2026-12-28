package com.homecare.domain.agreement;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/** 业务日、时刻统一按 Asia/Shanghai 解释（ADR-006 / 统一约定）。 */
public final class Times {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final ZoneOffset OFFSET = ZoneOffset.ofHours(8);

    private Times() {}

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public static OffsetDateTime now(Clock clock) {
        return OffsetDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.SECONDS), OFFSET);
    }

    public static OffsetDateTime offset(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(OFFSET);
    }
}
