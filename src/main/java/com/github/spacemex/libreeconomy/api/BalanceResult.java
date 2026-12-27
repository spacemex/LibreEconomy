package com.github.spacemex.libreeconomy.api;

/**
 * Represents the result of a monetary operation together
 * with its associated account balance.
 *
 * <p>For successful operations, the balance includes applicable
 * overdraft fees and automatic debt recovery.</p>
 *
 * <p>For unsuccessful operations, the balance may represent the
 * unchanged account balance, or zero if the account does not exist.</p>
 *
 * @param result  the monetary operation result
 * @param balance the associated balance in minor currency units
 */
public record BalanceResult(EconomyResult result, long balance) {

    /**
     * Determines whether the monetary operation succeeded.
     *
     * @return true if the operation succeeded
     */
    public boolean isSuccess() {
        return result.isSuccess();
    }
}