package com.github.spacemex.libreeconomy.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Provides monetary conversion and formatting utilities.
 *
 * <p>LibreEconomy stores monetary values as signed long integers
 * representing minor currency units to avoid floating-point
 * arithmetic during financial operations.</p>
 *
 * <p>Conversions into minor units use {@link RoundingMode#HALF_UP}
 * rounding. The currency scale is fixed at two decimal places.</p>
 *
 * <p>This utility does not enforce account-specific balance
 * restrictions or validate monetary transaction eligibility.</p>
 */
public final class Money {

    /**
     * Number of decimal places supported by monetary values.
     */
    public static final int SCALE = 2;

    private Money() {}

    /**
     * Converts a floating-point amount from major to minor units.
     *
     * <p>Intended primarily for compatibility with external APIs
     * that represent monetary amounts as doubles.</p>
     *
     * @param amount the amount in major currency units
     * @return the rounded amount in minor currency units
     * @throws NumberFormatException if the amount is not finite
     * @throws ArithmeticException   if the result exceeds long limits
     */
    public static long toMinor(double amount) {
        return toMinor(BigDecimal.valueOf(amount));
    }

    /**
     * Converts a decimal string from major to minor currency units.
     *
     * @param amount the decimal monetary amount
     * @return the rounded amount in minor currency units
     * @throws NumberFormatException if the string is not a valid decimal
     * @throws ArithmeticException   if the result exceeds long limits
     */
    public static long toMinor(String amount) {
        return toMinor(new BigDecimal(amount));
    }

    /**
     * Converts a decimal amount from major to minor currency units.
     *
     * <p>The amount is rounded to the supported currency scale
     * before being converted to an exact long value.</p>
     *
     * @param amount the decimal monetary amount
     * @return the rounded amount in minor currency units
     * @throws ArithmeticException if the result exceeds long limits
     */
    public static long toMinor(BigDecimal amount) {
        return amount.setScale(SCALE, RoundingMode.HALF_UP).movePointRight(SCALE).longValueExact();
    }

    /**
     * Converts minor currency units into an exact decimal amount.
     *
     * @param amount the amount in minor currency units
     * @return the amount in major currency units
     */
    public static BigDecimal toMajor(long amount) {
        return BigDecimal.valueOf(amount, SCALE);
    }

    /**
     * Converts minor currency units into a floating-point amount.
     *
     * <p>This conversion may lose precision and should primarily
     * be used when interacting with external APIs requiring doubles.</p>
     *
     * @param amount the amount in minor currency units
     * @return the amount in major currency units
     */
    public static double toDouble(long amount) {
        return toMajor(amount).doubleValue();
    }

    /**
     * Formats minor currency units as a plain decimal string.
     *
     * <p>The result contains no currency symbol, grouping
     * separators, or scientific notation.</p>
     *
     * @param amount the amount in minor currency units
     * @return the formatted decimal amount
     */
    public static String format(long amount) {
        return toMajor(amount).toPlainString();
    }
}