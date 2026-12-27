package com.github.spacemex.libreeconomy.config.policy;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Defines the server-wide rules for voluntary player payments.
 *
 * <p>These rules apply to the PaymentAPI and do not restrict
 * ordinary monetary transfers through the native economy API.</p>
 *
 * <p>Payment amounts and monetary limits are expressed in
 * minor currency units.</p>
 *
 * @param enabled                     whether voluntary payments are enabled
 * @param requireChecking             whether payments must originate from checking
 * @param minimumPayment              minimum permitted payment amount
 * @param maximumPayment              maximum payment amount, or -1 for unlimited
 * @param allowOfflinePayments        whether offline recipients are permitted
 * @param allowOverdraftPayments      whether checking payments may incur debt
 * @param honorIgnoredList            whether payment ignore lists are enforced
 * @param allowPlayerToggle           whether players may disable incoming payments
 * @param defaultAcceptPayments       default incoming payment preference
 * @param allowPlayerAccountSelection whether players may select a payment account
 * @param defaultPaymentAccount       configured default payment source
 * @param enabledAccounts             account types enabled by server configuration
 */
public record PaymentPolicy(boolean enabled, boolean requireChecking, long minimumPayment, long maximumPayment,
                            boolean allowOfflinePayments, boolean allowOverdraftPayments, boolean honorIgnoredList,
                            boolean allowPlayerToggle, boolean defaultAcceptPayments,
                            boolean allowPlayerAccountSelection, AccountType defaultPaymentAccount,
                            Set<AccountType> enabledAccounts) {

    /**
     * Constructs a validated payment policy and creates
     * an immutable copy of the enabled account types.
     *
     * @throws IllegalArgumentException if payment limits are invalid
     *                                  or the wallet account is disabled
     * @throws NullPointerException     if required account configuration is null
     */
    public PaymentPolicy {
        Objects.requireNonNull(defaultPaymentAccount);

        enabledAccounts = Set.copyOf(enabledAccounts);

        if (minimumPayment <= 0L) {
            throw new IllegalArgumentException("Minimum payment must be positive.");
        }

        if (maximumPayment != -1L && maximumPayment < minimumPayment) {
            throw new IllegalArgumentException("Maximum payment cannot be below the minimum.");
        }

        if (!enabledAccounts.contains(AccountType.WALLET)) {
            throw new IllegalArgumentException("Wallet accounts must be enabled.");
        }
    }

    /**
     * Checks whether an account type is enabled by server configuration.
     *
     * @param type the account type
     * @return true if the account type is enabled
     */
    public boolean isAccountEnabled(AccountType type) {
        return enabledAccounts.contains(type);
    }

    /**
     * Determines whether players may change their payment source.
     *
     * <p>Mandatory checking payments override player account selection.</p>
     *
     * @return true if individual payment account selection is permitted
     */
    public boolean canChangeAccount() {
        return allowPlayerAccountSelection && !requireChecking;
    }

    /**
     * Returns the account types available for individual payment selection.
     *
     * @return an immutable list of enabled account types in enum order,
     * or an empty list if account selection is prohibited
     */
    public List<AccountType> selectableAccounts() {
        if (!canChangeAccount()) {
            return List.of();
        }

        return Arrays.stream(AccountType.values()).filter(this::isAccountEnabled).toList();
    }

    /**
     * Resolves the default effective payment account.
     *
     * <p>Mandatory checking payments take precedence. Otherwise,
     * the configured default is used when enabled, with the wallet
     * serving as a fallback.</p>
     *
     * <p>If checking is mandatory but disabled, CHECKING is still
     * returned. The payment operation must reject that account.</p>
     *
     * @return the default effective payment account
     */
    public AccountType sourceAccount() {
        if (requireChecking) {
            return AccountType.CHECKING;
        }

        return isAccountEnabled(defaultPaymentAccount) ? defaultPaymentAccount : AccountType.WALLET;
    }

    /**
     * Resolves a saved preference against the current policy.
     *
     * <p>A saved preference is honored only when individual
     * account selection is permitted and the account type is enabled.</p>
     *
     * <p>This method does not modify the saved preference.
     * The resolved account must still be validated before payment.</p>
     *
     * @param preferred the saved account, or null if unset
     * @return the effective account used for payments
     * @see #sourceAccount()
     */
    public AccountType sourceAccount(AccountType preferred) {
        if (canChangeAccount() && preferred != null && isAccountEnabled(preferred)) {
            return preferred;
        }

        return sourceAccount();
    }
}