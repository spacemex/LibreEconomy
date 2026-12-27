package com.github.spacemex.libreeconomy.service;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.OfflineInterestPermission;
import com.github.spacemex.libreeconomy.config.policy.SavingsPolicy;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Coordinates periodic savings interest processing.
 *
 * <p>Interest eligibility is evaluated on the Minecraft server
 * thread, while account discovery and monetary operations
 * execute asynchronously through the player repository.</p>
 *
 * <p>Accounts are processed in bounded pages to avoid submitting
 * every eligible account in a single database operation batch.</p>
 *
 * <p>Persistent interest timestamps are managed by the repository.
 * Scheduled polling determines when accounts are examined,
 * rather than directly determining their payout interval.</p>
 *
 * <p>Service lifecycle operations and processing state are
 * intended to be accessed from the server thread.</p>
 *
 * @see SavingsPolicy
 * @see PlayerRepository
 * @see OfflineInterestPermission
 */
public final class InterestService implements AutoCloseable {

    /**
     * Permission required to receive savings interest when
     * permission-based eligibility is enabled.
     */
    public static final String PERMISSION = "libre-economy.banking.savings.interest";

    /**
     * Maximum number of accounts retrieved during each processing page.
     */
    private static final int PAGE_SIZE = 100;

    private final LibreEconomy plugin;
    private final PlayerRepository repository;
    private final SavingsPolicy policy;
    private final BukkitScheduler scheduler;

    private BukkitTask task;

    private boolean running;
    private boolean closed;

    /**
     * Constructs the periodic savings interest service.
     *
     * <p>Processing does not begin until {@link #start()} is called.</p>
     *
     * @param plugin     the owning plugin instance
     * @param repository the player repository used for interest processing
     * @param policy     the immutable savings interest policy
     */
    public InterestService(LibreEconomy plugin, PlayerRepository repository, SavingsPolicy policy) {
        this.plugin = plugin;
        this.repository = repository;
        this.policy = policy;
        this.scheduler = plugin.getServer().getScheduler();
    }

    /**
     * Starts periodic interest eligibility polling.
     *
     * <p>The polling interval is derived from the configured interest
     * interval and restricted to between one and sixty nominal seconds.</p>
     *
     * <p>Does nothing when interest is disabled, polling has already
     * started, or the service has been closed.</p>
     *
     * <p>Must be called on the Minecraft server thread.</p>
     */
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

    /**
     * Stops scheduled interest processing and closes the service.
     *
     * <p>Already submitted database operations are not explicitly
     * cancelled. Subsequent scheduled completion callbacks are
     * prevented from continuing interest processing.</p>
     *
     * <p>A closed service cannot be restarted.</p>
     *
     * <p>Must be called on the Minecraft server thread.</p>
     */
    @Override
    public void close() {
        closed = true;
        running = false;

        if (task != null) {
            task.cancel();

            task = null;
        }
    }

    /**
     * Begins a new interest processing pass.
     *
     * <p>Prevents overlapping passes by checking and updating
     * the current processing state before retrieving accounts.</p>
     *
     * <p>An empty cursor begins processing from the first account.</p>
     */
    private void beginPass() {
        if (running || closed) {
            return;
        }

        running = true;

        processPage("");
    }

    /**
     * Retrieves the next page of potentially due interest accounts.
     *
     * <p>Database retrieval occurs asynchronously. Results are
     * returned to the server thread before eligibility evaluation.</p>
     *
     * <p>A database retrieval failure terminates the current pass.</p>
     *
     * @param cursor exclusive player UUID cursor used for pagination
     */
    private void processPage(String cursor) {
        if (closed) {
            running = false;

            return;
        }

        try {
            repository.findDueInterestAccountsAsync(cursor, policy.intervalSeconds(), PAGE_SIZE).whenComplete((players, error) -> runOnMainThread(() -> {
                if (error != null) {
                    running = false;

                    logFailure(error);

                    return;
                }

                processPlayers(players);
            }));
        } catch (RuntimeException | LinkageError e) {
            running = false;

            logFailure(e);
        }
    }

    /**
     * Evaluates player eligibility and submits interest operations
     * for the current page of accounts.
     *
     * <p>Online status and permission checks are performed on the
     * server thread. Eligible accounts are submitted to the
     * repository for transactional interest processing.</p>
     *
     * <p>Processing waits asynchronously for all submitted operations
     * in the current page to complete before advancing the cursor.</p>
     *
     * <p>Individual eligibility failures are logged without preventing
     * other accounts in the page from being processed.</p>
     *
     * @param players the current page of potentially due player accounts
     */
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

            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.WARNING, "Failed to process interest eligibility for " + playerId, e);
            }
        }

        CompletableFuture.allOf(operations.toArray(CompletableFuture<?>[]::new)).whenComplete((ignored, error) -> runOnMainThread(() -> {
            if (error != null) {
                logFailure(error);
            }

            if (players.size() < PAGE_SIZE) {
                running = false;

                return;
            }

            String nextCursor = players.getLast().toString();

            processPage(nextCursor);
        }));
    }

    /**
     * Determines whether a player satisfies the online and
     * permission requirements for savings interest.
     *
     * <p>Online-only restrictions take precedence over permission
     * evaluation. Online players use Bukkit permission checks,
     * while offline players require an available offline permission
     * provider when permission enforcement is enabled.</p>
     *
     * <p>This method does not evaluate account balances, outstanding
     * debt, or persistent interest timestamps.</p>
     *
     * @param playerId        the player's unique identifier
     * @param offlineProvider optional offline permission resolver
     * @return true if the player satisfies the eligibility requirements
     */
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

    /**
     * Schedules a continuation on the Minecraft server thread.
     *
     * <p>The continuation is skipped if the service has been closed.
     * Scheduling failures caused by plugin disablement are ignored.</p>
     *
     * @param runnable the continuation to execute
     */
    private void runOnMainThread(Runnable runnable) {
        try {
            scheduler.runTask(plugin, () -> {
                if (closed) {
                    return;
                }

                try {
                    runnable.run();
                } catch (RuntimeException | LinkageError e) {
                    running = false;

                    logFailure(e);
                }
            });
        } catch (IllegalPluginAccessException ignored) {}
    }

    /**
     * Logs an interest processing failure.
     *
     * @param error the failure encountered during processing
     */
    private void logFailure(Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "Failed to process savings interest.", error);
    }
}