package com.github.spacemex.libreeconomy.config.policy;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Defines savings interest eligibility and allocation rules.
 *
 * <p>All monetary values are expressed in minor currency units.
 * The interest rate is expressed as a percentage, where 0.3
 * represents 0.3 percent per interest interval.</p>
 *
 * @param enabled                whether savings interest is enabled
 * @param requirePermission      whether interest requires permission
 * @param onlineOnly             whether only online players are eligible
 * @param rate                   interest percentage per interval
 * @param intervalSeconds        elapsed seconds between interest evaluations
 * @param minimumBalance         minimum eligible savings balance
 * @param maximumEligibleBalance maximum savings balance used for calculations,
 *                               or -1 for unlimited
 * @param maximumPayment         maximum interest per interval,
 *                               or -1 for unlimited
 * @param applyInterestToDebt    whether interest repays checking debt first
 * @param disallowWithDebt       whether outstanding debt prevents
 *                               interest from being credited to savings
 */
public record SavingsPolicy(boolean enabled, boolean requirePermission, boolean onlineOnly, BigDecimal rate,
                            long intervalSeconds, long minimumBalance, long maximumEligibleBalance, long maximumPayment,
                            boolean applyInterestToDebt, boolean disallowWithDebt) {

    /**
     * Constructs and validates a savings interest policy.
     *
     * @throws IllegalArgumentException if the interest rate,
     *                                  interval, or monetary limits are invalid
     */
    public SavingsPolicy {
        if (rate == null || rate.signum() < 0 || intervalSeconds < 1 || minimumBalance < 0 || maximumEligibleBalance < -1 || maximumPayment < -1) {
            throw new IllegalArgumentException("Invalid savings interest policy.");
        }
    }

    /**
     * Represents the distribution of calculated savings interest.
     *
     * @param debtPayment   interest allocated toward checking debt
     * @param savingsCredit interest allocated toward the savings balance
     */
    public record Allocation(long debtPayment, long savingsCredit) {

        /**
         * Represents an evaluation that produces no monetary changes.
         */
        public static final Allocation NONE = new Allocation(0L, 0L);
    }

    /**
     * Calculates the interest allocation for the supplied account balances.
     *
     * <p>Interest is calculated using the eligible savings balance,
     * rounded down to whole minor currency units, and restricted by
     * the configured maximum payment.</p>
     *
     * <p>When debt repayment is enabled, calculated interest is first
     * allocated toward outstanding checking debt.</p>
     *
     * <p>If savings interest is disallowed while debt exists,
     * any remaining interest is forfeited when debt was present
     * at the beginning of the calculation.</p>
     *
     * <p>This method performs no database operations and does not
     * evaluate player permissions, online status, or interest scheduling.</p>
     *
     * @param savings  the current savings balance in minor currency units
     * @param checking the current checking balance in minor currency units
     * @return the calculated interest allocation
     */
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