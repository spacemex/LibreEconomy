package com.github.spacemex.libreeconomy.model;

import com.github.spacemex.libreeconomy.api.AccountType;

import java.util.UUID;

public record PlayerAccount(UUID playerId, long balance, long checkingBalance, long savingsBalance) {

    public long getBalance(AccountType type) {
        return switch (type) {
            case WALLET -> balance;
            case CHECKING -> checkingBalance;
            case SAVINGS -> savingsBalance;
        };
    }

    public boolean hasDebt() {
        return checkingBalance < 0;
    }
}
