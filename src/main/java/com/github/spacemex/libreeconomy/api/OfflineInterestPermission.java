package com.github.spacemex.libreeconomy.api;

import java.util.UUID;

@FunctionalInterface
public interface OfflineInterestPermission {

    /**
     * Checks an offline player's interest permission.
     * <p>
     * Called on the server thread. Implementations must
     * avoid blocking database or network operations.
     * <p>
     * Return false when permission cannot be verified.
     */
    boolean hasPermission(UUID playerId, String permission);
}