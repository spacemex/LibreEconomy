package com.github.spacemex.libreeconomy.config.policy;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record SavingsPolicy(boolean enabled, boolean requirePermission, boolean onlineOnly, BigDecimal rate,
                            long intervalSeconds, long minimumBalance, long maximumEligibleBalance, long maximumPayment,
                            boolean applyInterestToDebt, boolean disallowWithDebt) {

    public SavingsPolicy {
        if (rate == null || rate.signum() < 0 || intervalSeconds < 1 || minimumBalance < 0 || maximumEligibleBalance < -1 || maximumPayment < -1) {
            throw new IllegalArgumentException("Invalid savings interest policy.");
        }
    }

    public record Allocation(long debtPayment, long savingsCredit) {
        public static final Allocation NONE = new Allocation(0L, 0L);
    }

    public Allocation calculate(long savings, long checking) {
        if (!enabled || savings < minimumBalance || savings <= 0L) {
            return Allocation.NONE;
        }

        boolean hasDebt = checking < 0L;

        if (hasDebt && disallowWithDebt && !applyInterestToDebt) {
            return Allocation.NONE;
        }

        long eligible = maximumEligibleBalance == -1L ? savings : Math.min(savings, maximumEligibleBalance);
        long cap = maximumPayment == -1L ? Long.MAX_VALUE : maximumPayment;
        long interest = BigDecimal.valueOf(eligible).multiply(rate).movePointLeft(2).setScale(0, RoundingMode.DOWN).min(BigDecimal.valueOf(cap)).longValueExact();
        long debtPayment = 0L;

        if (hasDebt && applyInterestToDebt) {
            long debt = checking == Long.MIN_VALUE ? Long.MAX_VALUE : -checking;

            debtPayment = Math.min(debt, interest);
        }

        long savingsCredit = hasDebt && disallowWithDebt ? 0L : Math.min(interest - debtPayment, Long.MAX_VALUE - savings);

        return new Allocation(debtPayment, savingsCredit);
    }
}