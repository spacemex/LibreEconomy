package com.github.spacemex.libreeconomy.config.policy;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public record PaymentPolicy(boolean enabled, boolean requireChecking, long minimumPayment, long maximumPayment,
                            boolean allowOfflinePayments, boolean allowOverdraftPayments, boolean honorIgnoredList,
                            boolean allowPlayerToggle, boolean defaultAcceptPayments,
                            boolean allowPlayerAccountSelection, AccountType defaultPaymentAccount,
                            Set<AccountType> enabledAccounts) {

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

    public boolean isAccountEnabled(AccountType type) {
        return enabledAccounts.contains(type);
    }

    public boolean canChangeAccount() {
        return allowPlayerAccountSelection && !requireChecking;
    }

    public List<AccountType> selectableAccounts() {
        if (!canChangeAccount()) {
            return List.of();
        }

        return Arrays.stream(AccountType.values()).filter(this::isAccountEnabled).toList();
    }

    /**
     * Returns the default effective payment account.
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
     * @param preferred the saved account, or null if unset
     * @return the effective account used for payments
     */
    public AccountType sourceAccount(AccountType preferred) {
        if (canChangeAccount() && preferred != null && isAccountEnabled(preferred)) {
            return preferred;
        }

        return sourceAccount();
    }
}