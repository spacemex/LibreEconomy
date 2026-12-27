package com.github.spacemex.libreeconomy.api;

public record BalanceResult(EconomyResult result, long balance) {

    public boolean isSuccess() {
        return result.isSuccess();
    }
}