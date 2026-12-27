package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import com.github.spacemex.libreeconomy.model.PaymentPreferences;
import com.github.spacemex.libreeconomy.model.PlayerAccount;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Provides asynchronously refreshed economy snapshots
 * for display-oriented integrations.
 *
 * <p>Snapshots are loaded on demand and retained in a bounded,
 * access-ordered cache indexed by player UUID.</p>
 *
 * <p>Refresh attempts are rate-limited per player. Existing
 * snapshots remain available during refresh operations until
 * they exceed the maximum permitted staleness.</p>
 *
 * <p>Cache entries and lifecycle state are protected through
 * synchronization on the entries map. Database operations
 * are submitted outside the synchronized lookup section.</p>
 *
 * <p>Account and payment preference snapshots are retrieved
 * separately and do not represent a single atomic database read.</p>
 *
 * <p>This cache must never be used to authorize monetary
 * transactions or validate available funds.</p>
 */
public final class PlaceholderSnapshotCache implements AutoCloseable {

    /**
     * Represents the cached economy information for a player.
     *
     * <p>An empty account optional indicates that no economy account
     * was found. Payment preferences may also be absent.</p>
     *
     * <p>The contained values represent previously retrieved data
     * and may no longer reflect the current database state.</p>
     *
     * @param account     the retrieved account snapshot, if present
     * @param preferences the retrieved payment preferences, if present
     */
    public record Snapshot(Optional<PlayerAccount> account, Optional<PaymentPreferences> preferences) {}

    /**
     * Maintains the cached snapshot and refresh state for one player.
     *
     * <p>Tracks refresh attempts separately from successful updates,
     * allowing unsuccessful refresh attempts to remain rate-limited.</p>
     *
     * <p>Access to mutable entry state must be synchronized
     * on the owning cache's entries map.</p>
     */
    private static final class Entry {

        private Snapshot snapshot;

        /**
         * Monotonic timestamp of the most recent refresh attempt.
         */
        private long lastAttempt;
        /**
         * Monotonic timestamp of the most recent successful refresh.
         */
        private long lastUpdated;

        /**
         * Indicates whether an initial refresh has been attempted.
         */
        private boolean attempted;
        /**
         * Indicates whether a refresh operation is currently pending.
         */
        private boolean loading;
    }

    private final LibreEconomyAPI economy;
    private final PaymentAPI payments;
    private final Logger logger;

    private final long refreshNanos;
    private final long maxStaleNanos;
    private final int maximumEntries;

    /**
     * Access-ordered cache of player snapshots.
     *
     * <p>Also acts as the synchronization monitor for cache
     * entries, refresh state, and lifecycle state.</p>
     */
    private final Map<UUID, Entry> entries = new LinkedHashMap<>(16, 0.75F, true);

    private boolean closed;

    /**
     * Constructs a bounded, asynchronously refreshed snapshot cache.
     *
     * <p>The maximum permitted snapshot age is the greater of
     * thirty seconds or six times the refresh interval.</p>
     *
     * <p>Construction does not submit any database operations.
     * Snapshots are retrieved lazily when requested.</p>
     *
     * @param economy        the native economy API
     * @param payments       the payment preferences API
     * @param logger         the logger used to report refresh failures
     * @param refreshSeconds minimum interval between refresh attempts
     * @param maximumEntries maximum number of retained cache entries
     * @throws IllegalArgumentException if the refresh interval is outside
     *                                  1-3600 seconds or the cache size
     *                                  is not positive
     */
    public PlaceholderSnapshotCache(LibreEconomyAPI economy, PaymentAPI payments, Logger logger, int refreshSeconds, int maximumEntries) {
        if (refreshSeconds < 1 || refreshSeconds > 3600) {
            throw new IllegalArgumentException("Refresh interval must be 1-3600 seconds.");
        }

        if (maximumEntries < 1) {
            throw new IllegalArgumentException("Cache size must be positive.");
        }

        this.economy = economy;
        this.payments = payments;
        this.logger = logger;
        this.refreshNanos = TimeUnit.SECONDS.toNanos(refreshSeconds);
        this.maxStaleNanos = Math.max(TimeUnit.SECONDS.toNanos(30), refreshNanos * 6);
        this.maximumEntries = maximumEntries;
    }

    /**
     * Retrieves an available player snapshot without waiting for SQL.
     *
     * <p>Creates a cache entry when necessary and schedules a refresh
     * when the configured refresh interval permits another attempt.</p>
     *
     * <p>Only one refresh is tracked per cache entry at a time.</p>
     *
     * <p>Previously retrieved snapshots may be returned while another
     * refresh is pending. Snapshots exceeding the maximum permitted
     * age are not returned.</p>
     *
     * <p>If the cache is full, an eligible least-recently-used entry
     * is evicted. New requests cannot allocate entries when all
     * existing entries are currently being refreshed.</p>
     *
     * @param playerId the player's unique identifier
     * @return the available snapshot, or null when no usable snapshot exists
     */
    public Snapshot get(UUID playerId) {
        Entry entry;
        Snapshot snapshot;

        boolean refresh = false;

        synchronized (entries) {
            if (closed) {
                return null;
            }

            long now = System.nanoTime();

            entry = entries.get(playerId);

            if (entry == null) {
                if (entries.size() >= maximumEntries && !evictEntry()) {
                    return null;
                }

                entry = new Entry();
                entries.put(playerId, entry);
            }

            snapshot = entry.snapshot;

            if (snapshot != null && now - entry.lastUpdated >= maxStaleNanos) {
                snapshot = null;
            }

            if (!entry.loading && (!entry.attempted || now - entry.lastAttempt >= refreshNanos)) {
                entry.loading = true;
                entry.attempted = true;
                entry.lastAttempt = now;

                refresh = true;
            }
        }

        if (refresh) {
            refresh(playerId, entry);
        }

        return snapshot;
    }

    /**
     * Evicts the least recently accessed entry that is not loading.
     *
     * <p>Entries with pending refresh operations are skipped.</p>
     *
     * <p>Must be called while synchronized on the entries map.</p>
     *
     * @return true if an entry was removed
     */
    private boolean evictEntry() {
        var iterator = entries.entrySet().iterator();

        while (iterator.hasNext()) {
            var candidate = iterator.next();

            if (!candidate.getValue().loading) {
                iterator.remove();

                return true;
            }
        }

        return false;
    }

    /**
     * Asynchronously retrieves account and payment preference snapshots.
     *
     * <p>Account information remains available when payment preference
     * retrieval fails. Preference-specific placeholders remain unavailable
     * until a subsequent successful refresh.</p>
     *
     * @param playerId the player being refreshed
     * @param entry    the corresponding cache entry
     */
    private void refresh(UUID playerId, Entry entry) {
        try {
            economy.findAccountAsync(playerId).thenCompose(account -> {
                if (account.isEmpty()) {
                    return CompletableFuture.completedFuture(new Snapshot(account, Optional.empty()));
                }

                try {
                    return payments.getPreferencesAsync(playerId).handle((preferences, error) -> {
                        if (error != null) {
                            logger.log(Level.WARNING, "Failed to refresh payment preferences for " + playerId, error);

                            return new Snapshot(account, Optional.empty());
                        }

                        return new Snapshot(account, preferences);
                    });
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "Failed to retrieve payment preferences for " + playerId, e);

                    return CompletableFuture.completedFuture(new Snapshot(account, Optional.empty()));
                }
            }).whenComplete((snapshot, error) -> finish(playerId, entry, snapshot, error));
        } catch (RuntimeException e) {
            finish(playerId, entry, null, e);
        }
    }

    /**
     * Handles completion of an asynchronous snapshot refresh.
     *
     * <p>Updates cache state while holding the entries monitor.
     * Results are discarded if the cache has been closed or the
     * original entry is no longer associated with the player.</p>
     *
     * <p>Successful refreshes replace the cached snapshot and update
     * its freshness timestamp.</p>
     *
     * <p>Failed refreshes retain the previous snapshot and clear
     * the loading state. The previous refresh attempt timestamp
     * remains unchanged, preserving refresh rate limiting.</p>
     *
     * @param playerId the player's unique identifier
     * @param entry    the entry associated with the completed refresh
     * @param snapshot the retrieved snapshot, or null on failure
     * @param error    the refresh failure, or null on success
     */
    private void finish(UUID playerId, Entry entry, Snapshot snapshot, Throwable error) {
        synchronized (entries) {
            if (closed || entries.get(playerId) != entry) {
                return;
            }

            entry.loading = false;

            if (error == null) {
                entry.snapshot = snapshot;
                entry.lastUpdated = System.nanoTime();
            }
        }

        if (error != null) {
            logger.log(Level.WARNING, "Failed to refresh economy placeholders for " + playerId, error);
        }
    }

    /**
     * Closes the snapshot cache and releases all retained entries.
     *
     * <p>Subsequent requests return null and pending refresh
     * completions cannot repopulate the cache.</p>
     *
     * <p>Already submitted database operations are not explicitly
     * cancelled by this method.</p>
     */
    @Override
    public void close() {
        synchronized (entries) {
            closed = true;

            entries.clear();
        }
    }
}