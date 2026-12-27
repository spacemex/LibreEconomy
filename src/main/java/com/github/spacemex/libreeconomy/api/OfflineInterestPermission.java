package com.github.spacemex.libreeconomy.api;

import java.util.UUID;

/**
 * Optional permission resolver for offline savings interest eligibility.
 *
 * <p>Third-party permission integrations may register an implementation
 * through Bukkit's ServicesManager to provide permission information
 * for players who are not currently online.</p>
 *
 * <p>Implementations must be non-blocking because permission
 * checks execute on the Minecraft server thread.</p>
 */
@FunctionalInterface
public interface OfflineInterestPermission {

    /**
     * Checks an offline player's interest permission.
     *
     * <p>Called on the server thread. Implementations must
     * avoid blocking database or network operations.</p>
     *
     * <p>Return false when permission cannot be verified.</p>
     *
     * @param playerId   the player's unique identifier
     * @param permission the permission node to evaluate
     * @return true if the player has the specified permission
     */
    boolean hasPermission(UUID playerId, String permission);
}