package com.ledgerlens.validation;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** BigDecimal-only monetary helpers with an explicit rounding strategy (HALF_UP). */
final class MoneyUtils {

    private MoneyUtils() {
    }

    static BigDecimal round(BigDecimal value, int scale) {
        return value.setScale(scale, RoundingMode.HALF_UP);
    }

    /** True when |a - b| <= tolerance. */
    static boolean within(BigDecimal a, BigDecimal b, BigDecimal tolerance) {
        return a.subtract(b).abs().compareTo(tolerance) <= 0;
    }

    static boolean isNegative(BigDecimal v) {
        return v != null && v.signum() < 0;
    }

    static BigDecimal zeroIfNull(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    static String str(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    static String clip(String s) {
        return s == null || s.length() <= 500 ? s : s.substring(0, 497) + "...";
    }
}
