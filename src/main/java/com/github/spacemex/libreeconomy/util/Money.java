package com.github.spacemex.libreeconomy.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {

    public static final int SCALE = 2;

    private Money() {}

    public static long toMinor(double amount) {
        return toMinor(BigDecimal.valueOf(amount));
    }

    public static long toMinor(String amount) {
        return toMinor(new BigDecimal(amount));
    }

    public static long toMinor(BigDecimal amount) {
        return amount.setScale(SCALE, RoundingMode.HALF_UP).movePointRight(SCALE).longValueExact();
    }

    public static BigDecimal toMajor(long amount) {
        return BigDecimal.valueOf(amount, SCALE);
    }

    public static double toDouble(long amount) {
        return toMajor(amount).doubleValue();
    }

    public static String format(long amount) {
        return toMajor(amount).toPlainString();
    }
}