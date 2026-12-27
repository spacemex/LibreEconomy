package com.github.spacemex.libreeconomy.api;

public enum EconomyResult {
    SUCCESS,
    ACCOUNT_NOT_FOUND,
    ACCOUNT_DISABLED,
    INVALID_AMOUNT,
    INSUFFICIENT_FUNDS,
    BALANCE_LIMIT,
    SAME_ACCOUNT,
    OVERDRAFT_LIMIT,
    INSUFFICIENT_DEBT,
    PAYMENTS_DISABLED,
    PAYMENT_REJECTED,
    PAYMENT_BELOW_MINIMUM,
    PAYMENT_ABOVE_MAXIMUM,
    OFFLINE_PAYMENT_DISABLED,
    PREFERENCE_DISABLED,
    CONFLICT;

    public boolean isSuccess() {
        return this == SUCCESS;
    }
}