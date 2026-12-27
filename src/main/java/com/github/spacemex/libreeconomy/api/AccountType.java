package com.github.spacemex.libreeconomy.api;

/**
 * Supported personal economy account types.
 *
 * <p>All account types belong to an individual player.
 * Account availability and behavior are controlled by
 * the server's economy configuration.</p>
 */
public enum AccountType {

    /**
     * Primary spending account.
     *
     * <p>Always enabled and cannot contain a negative balance.
     * Used by the Vault economy integration.</p>
     */
    WALLET,

    /**
     * Personal checking account.
     *
     * <p>May support overdrafts, outstanding debt, and
     * associated fees when permitted by server policy.</p>
     */
    CHECKING,

    /**
     * Personal savings account.
     *
     * <p>May earn periodic interest when configured.
     * Savings accounts cannot contain a negative balance.</p>
     */
    SAVINGS
}