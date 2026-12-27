package com.github.spacemex.libreeconomy.service;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.OfflineInterestPermission;
import com.github.spacemex.libreeconomy.model.SavingsPolicy;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public final class InterestService implements AutoCloseable {
    public static final String PERMISSION = "libre-economy.banking.savings.interest";

    private static final int PAGE_SIZE = 100;

    private final LibreEconomy plugin;
    private final PlayerRepository repository;
    private final SavingsPolicy policy;
    private final BukkitScheduler scheduler;

    private BukkitTask task;

    private boolean running;
    private boolean closed;

    public InterestService(LibreEconomy plugin, PlayerRepository repository, SavingsPolicy policy) {
        this.plugin = plugin;
        this.repository = repository;
        this.policy = policy;
        this.scheduler = plugin.getServer().getScheduler();
    }

    public void start() {
        if (!policy.enabled() || task != null || closed) {
            return;
        }

        long pollTicks = Math.min(60L, Math.max(1L, policy.intervalSeconds() / 4L)) * 20L;

        task = scheduler.runTaskTimer(plugin, this::beginPass, 20L, pollTicks);

        plugin.getLogger().info("Savings interest enabled." + " | Rate: " + policy.rate() + "%" + " | Interval: " + policy.intervalSeconds() + " seconds");

        if (policy.requirePermission() && !policy.onlineOnly() && plugin.getServer().getServicesManager().load(OfflineInterestPermission.class) == null) {
            plugin.getLogger().warning("No offline interest permission provider found. " + "Permission-based interest requires " + "players to be online.");
        }
    }

    @Override
    public void close() {
        closed = true;

        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void beginPass() {
        if (running || closed) {
            return;
        }

        running = true;

        processPage("");
    }

    private void processPage(String cursor) {
        if (closed) {
            running = false;
            return;
        }

        repository.findDueInterestAccountsAsync(cursor, policy.intervalSeconds(), PAGE_SIZE).whenComplete((players, error) ->
                runOnMainThread(() -> {
                    if (error != null) {
                        logFailure(error);
                        running = false;
                        return;
                    }

                    processPlayers(players);
                })
        );
    }

    private void processPlayers(List<UUID> players) {
        if (players.isEmpty()) {
            running = false;
            return;
        }

        List<CompletableFuture<?>> operations = new ArrayList<>();

        var permissionProvider = plugin.getServer().getServicesManager().load(OfflineInterestPermission.class);

        for (UUID playerId : players) {
            try {
                if (!isEligible(playerId, permissionProvider)) {
                    continue;
                }

                operations.add(repository.applyInterestAsync(playerId, policy));

            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING, "Failed to process interest eligibility for " + playerId, e);
            }
        }

        CompletableFuture.allOf(operations.toArray(CompletableFuture<?>[]::new)).whenComplete((ignored, error) ->
                runOnMainThread(() -> {
                    if (error != null) {
                        logFailure(error);
                    }

                    if (players.size() < PAGE_SIZE) {
                        running = false;
                        return;
                    }

                    String nextCursor = players.getLast().toString();

                    processPage(nextCursor);
                })
        );
    }

    private boolean isEligible(UUID playerId, OfflineInterestPermission offlineProvider) {
        var player = plugin.getServer().getPlayer(playerId);
        boolean online = player != null && player.isOnline();

        if (policy.onlineOnly() && !online) {
            return false;
        }

        if (!policy.requirePermission()) {
            return true;
        }

        if (online) {
            return player.hasPermission(PERMISSION);
        }

        return offlineProvider != null && offlineProvider.hasPermission(playerId, PERMISSION);
    }

    private void runOnMainThread(Runnable runnable) {
        try {
            scheduler.runTask(plugin, () -> {
                if (!closed) {
                    runnable.run();
                }
            });

        } catch (IllegalPluginAccessException ignored) {
        }
    }

    private void logFailure(Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "Failed to process savings interest.", error);
    }
}