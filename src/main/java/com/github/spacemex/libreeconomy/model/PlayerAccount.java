package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.UUID;

/**
 * Immutable snapshot of a player's economy account.
 *
 * <p>All balances are represented in minor currency units.
 * Checking balances may be negative when the player has
 * outstanding overdraft debt.</p>
 *
 * <p>This snapshot does not automatically reflect subsequent
 * database changes.</p>
 *
 * @param playerId        the account owner's unique identifier
 * @param balance         the wallet balance
 * @param checkingBalance the checking account balance
 * @param savingsBalance  the savings account balance
 */
public record PlayerAccount(UUID playerId, long balance, long checkingBalance, long savingsBalance) {

    /**
     * Returns the stored balance for the specified account type.
     *
     * <p>This method does not perform a database query or
     * check whether the account type is enabled.</p>
     *
     * @param type the account type
     * @return the balance in minor currency units
     */
    public long getBalance(AccountType type) {
        return switch (type) {
            case WALLET -> balance;
            case CHECKING -> checkingBalance;
            case SAVINGS -> savingsBalance;
        };
    }

    /**
     * Determines whether the player has outstanding checking debt.
     *
     * @return true if the checking balance is negative
     */
    public boolean hasDebt() {
        return checkingBalance < 0;
    }
}
