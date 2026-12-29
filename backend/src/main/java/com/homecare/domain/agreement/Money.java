package com.homecare.domain.agreement;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 金额规范：入账保留两位小数，JSON 输出去掉无意义的尾随零（2800.00 → 2800）。 */
public final class Money {
    public static final BigDecimal MAX = new BigDecimal("99999999.99");

    private Money() {}

    public static boolean isValid(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(MAX) > 0) {
            return false;
        }
        try {
            value.setScale(2, RoundingMode.UNNECESSARY);
            return true;
        } catch (ArithmeticException tooManyDecimals) {
            return false;
        }
    }

    public static BigDecimal stored(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    public static BigDecimal json(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal stripped = value.stripTrailingZeros();
        if (stripped.scale() < 0) {
            stripped = stripped.setScale(0);
        }
        return stripped;
    }
}
