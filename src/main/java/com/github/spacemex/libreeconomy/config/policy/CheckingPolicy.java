package com.github.spacemex.libreeconomy.config.policy;

/**
 * Defines the rules governing personal checking accounts.
 *
 * <p>All monetary values are expressed in minor currency units.</p>
 *
 * <p>The maximum overdraft is a soft debt limit evaluated before
 * applying an overdraft fee. Outstanding debt may therefore exceed
 * this limit after a fee is charged.</p>
 *
 * @param allowOverdraft whether checking accounts may borrow funds
 * @param maxOverdraft   maximum permitted debt before applying fees
 * @param overdraftFee   fee charged for an applicable overdraft debit
 * @param autoCollect    whether eligible incoming wallet funds
 *                       automatically repay outstanding checking debt
 */
public record CheckingPolicy(boolean allowOverdraft, long maxOverdraft, long overdraftFee, boolean autoCollect) {

    /**
     * Constructs and validates a checking policy.
     *
     * @throws IllegalArgumentException if a monetary value is negative
     *                                  or the combined limit and fee
     *                                  exceed supported monetary limits
     */
    public CheckingPolicy {
        if (maxOverdraft < 0) {
            throw new IllegalArgumentException("Maximum overdraft cannot be negative.");
        }

        if (overdraftFee < 0) {
            throw new IllegalArgumentException("Overdraft fee cannot be negative.");
        }

        if (maxOverdraft > Long.MAX_VALUE - overdraftFee) {
            throw new IllegalArgumentException("Maximum overdraft and fee exceed monetary limits.");
        }
    }
}