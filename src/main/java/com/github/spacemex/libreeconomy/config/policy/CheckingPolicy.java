package com.github.spacemex.libreeconomy.config.policy;

public record CheckingPolicy(boolean allowOverdraft, long maxOverdraft, long overdraftFee, boolean autoCollect) {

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