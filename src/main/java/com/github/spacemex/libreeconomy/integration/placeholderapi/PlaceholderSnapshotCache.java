package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import com.github.spacemex.libreeconomy.model.PlayerAccount;
import com.github.spacemex.libreeconomy.model.PaymentPreferences;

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
 * <p>
 * This cache must never be used to authorize monetary
 * transactions or validate available funds.
 */
public final class PlaceholderSnapshotCache
        implements AutoCloseable {

    public record Snapshot(
            Optional<PlayerAccount> account,
            Optional<PaymentPreferences> preferences
    ) {
    }

    private static final class Entry {

        private Snapshot snapshot;

        private long lastAttempt;
        private long lastUpdated;

        private boolean attempted;
        private boolean loading;
    }

    private final LibreEconomyAPI economy;
    private final PaymentAPI payments;
    private final Logger logger;

    private final long refreshNanos;
    private final long maxStaleNanos;
    private final int maximumEntries;

    private final Map<UUID, Entry> entries =
            new LinkedHashMap<>(16, 0.75F, true);

    private boolean closed;

    public PlaceholderSnapshotCache(
            LibreEconomyAPI economy,
            PaymentAPI payments,
            Logger logger,
            int refreshSeconds,
            int maximumEntries
    ) {

        if (refreshSeconds < 1 || refreshSeconds > 3600) {
            throw new IllegalArgumentException(
                    "Refresh interval must be 1-3600 seconds."
            );
        }

        if (maximumEntries < 1) {
            throw new IllegalArgumentException(
                    "Cache size must be positive."
            );
        }

        this.economy = economy;
        this.payments = payments;
        this.logger = logger;

        this.refreshNanos = TimeUnit.SECONDS.toNanos(
                refreshSeconds
        );

        this.maxStaleNanos = Math.max(
                TimeUnit.SECONDS.toNanos(30),
                refreshNanos * 6
        );

        this.maximumEntries = maximumEntries;
    }

    /**
     * Returns an available snapshot without waiting for SQL.
     * <p>
     * A missing or expired snapshot triggers an asynchronous
     * refresh. Returns null while no usable snapshot exists.
     */
    public Snapshot get(UUID playerId) {

        Entry entry;
        Snapshot snapshot;
        boolean refresh = false;

        long now = System.nanoTime();

        synchronized (entries) {

            if (closed) {
                return null;
            }

            entry = entries.get(playerId);

            if (entry == null) {

                if (entries.size() >= maximumEntries
                        && !evictEntry()) {

                    return null;
                }

                entry = new Entry();

                entries.put(playerId, entry);
            }

            snapshot = entry.snapshot;

            if (snapshot != null
                    && now - entry.lastUpdated
                    >= maxStaleNanos) {

                snapshot = null;
            }

            if (!entry.loading
                    && (!entry.attempted
                    || now - entry.lastAttempt
                    >= refreshNanos)) {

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
     * Evicts the least recently used entry that is not
     * currently being loaded.
     * <p>
     * Must be called while synchronized on entries.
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

    private void refresh(UUID playerId, Entry entry) {

        try {

            economy.findAccountAsync(playerId)

                    .thenCompose(account -> {

                        if (account.isEmpty()) {

                            return CompletableFuture.completedFuture(
                                    new Snapshot(
                                            account,
                                            Optional.empty()
                                    )
                            );
                        }

                        return payments
                                .getPreferencesAsync(playerId)
                                .thenApply(preferences ->
                                        new Snapshot(
                                                account,
                                                preferences
                                        )
                                );
                    })

                    .whenComplete((snapshot, error) ->
                            finish(
                                    playerId,
                                    entry,
                                    snapshot,
                                    error
                            )
                    );

        } catch (RuntimeException e) {

            finish(playerId, entry, null, e);
        }
    }

    private void finish(
            UUID playerId,
            Entry entry,
            Snapshot snapshot,
            Throwable error
    ) {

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

            logger.log(
                    Level.WARNING,
                    "Failed to refresh economy placeholders for "
                            + playerId,
                    error
            );
        }
    }

    @Override
    public void close() {

        synchronized (entries) {

            closed = true;
            entries.clear();
        }
    }
}