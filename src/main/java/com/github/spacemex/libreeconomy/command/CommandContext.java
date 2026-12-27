package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.service.EconomyService;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Messages;
import com.github.spacemex.libreeconomy.util.Money;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.scheduler.BukkitScheduler;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Provides shared dependencies and utilities for economy commands.
 *
 * <p>Centralizes player resolution, monetary argument parsing,
 * permission checks, message formatting, and asynchronous
 * command completion.</p>
 *
 * <p>Operations involving Bukkit players, command senders,
 * and server state are intended to execute on the server thread.</p>
 */
public final class CommandContext {

    final LibreEconomy plugin;
    final EconomyService economy;
    final Messages messages;
    final CurrencyFormat currency;

    private final BukkitScheduler scheduler;

    /**
     * Constructs the shared command context.
     *
     * @param plugin   the owning plugin instance
     * @param messages the configured message service
     */
    public CommandContext(LibreEconomy plugin, Messages messages) {
        this.plugin = plugin;
        this.economy = plugin.getEconomyService();
        this.messages = messages;
        this.currency = plugin.getEconomyConfig().currency();
        this.scheduler = plugin.getServer().getScheduler();
    }

    /**
     * Represents a resolved command target.
     *
     * @param id   the target's unique identifier
     * @param name the resolved player name
     */
    public record Target(UUID id, String name) {}

    /**
     * Resolves a player using their known name.
     *
     * <p>Online players are checked first using an exact-name lookup.
     * If no online player is found, the server's known offline players
     * are searched using case-insensitive name matching.</p>
     *
     * <p>Ambiguous offline names associated with different UUIDs
     * are rejected rather than selecting an arbitrary account.</p>
     *
     * <p>This method does not create economy accounts.</p>
     *
     * @param name the player name to resolve
     * @return the resolved target, or null if unavailable or ambiguous
     */
    public Target findTarget(String name) {
        var online = plugin.getServer().getPlayerExact(name);

        if (online != null) {
            return new Target(online.getUniqueId(), online.getName());
        }

        Target found = null;

        for (var offline : plugin.getServer().getOfflinePlayers()) {
            String offlineName = offline.getName();

            if (offlineName != null && offlineName.equalsIgnoreCase(name)) {
                var candidate = new Target(offline.getUniqueId(), offlineName);

                if (found != null && !found.id().equals(candidate.id())) {
                    return null;
                }

                found = candidate;
            }
        }

        return found;
    }

    /**
     * Resolves a command target and reports unsuccessful resolution.
     *
     * @param sender the command sender receiving error messages
     * @param name   the player name to resolve
     * @return the resolved target, or null if resolution fails
     */
    public Target resolveTarget(CommandSender sender, String name) {
        Target target = findTarget(name);

        if (target == null) {
            messages.send(sender, "general.player-not-found", "player", name);
        }

        return target;
    }

    /**
     * Parses a command argument into minor currency units.
     *
     * <p>Accepts unsigned decimal numbers containing at most
     * two fractional digits and a maximum input length of
     * 32 characters.</p>
     *
     * <p>Negative amounts, scientific notation, grouping separators,
     * currency symbols, and excess decimal precision are rejected.</p>
     *
     * <p>Unlike general monetary conversion, command argument
     * parsing does not round the supplied amount.</p>
     *
     * @param input     the monetary argument in major currency units
     * @param allowZero whether a zero amount is permitted
     * @return the exact amount in minor currency units
     * @throws IllegalArgumentException if the input format or amount is invalid
     * @throws ArithmeticException if the converted value exceeds long limits
     */
    public long parseAmount(String input, boolean allowZero) {
        if (input.length() > 32 || !input.matches("[0-9]+(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException("Invalid monetary amount.");
        }

        long amount = new BigDecimal(input).movePointRight(Money.SCALE).longValueExact();

        if (amount < 0 || (!allowZero && amount == 0)) {
            throw new IllegalArgumentException("Invalid monetary amount.");
        }

        return amount;
    }

    /**
     * Checks whether a command sender possesses a permission.
     *
     * <p>Sends the configured permission error when access is denied.</p>
     *
     * @param sender     the command sender
     * @param permission the required permission node
     * @return true if the sender possesses the permission
     */
    public boolean requirePermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }

        messages.send(sender, "general.no-permission");

        return false;
    }

    /**
     * Handles completion of an asynchronous command operation.
     *
     * <p>Schedules completion handling on the Minecraft server thread
     * so callbacks can safely interact with Bukkit objects.</p>
     *
     * <p>Exceptional completions are logged and reported to the sender.
     * The supplied callback is invoked only when the future completes
     * normally, including normally returned unsuccessful economy results.</p>
     *
     * <p>Completion scheduling failures caused by plugin disablement
     * are ignored.</p>
     *
     * @param sender   the command sender receiving error messages
     * @param future   the asynchronous operation
     * @param callback the normal completion handler
     * @param <T>      the operation result type
     */
    public <T> void complete(CommandSender sender, CompletableFuture<T> future, Consumer<T> callback) {
        future.whenComplete((result, throwable) -> {
            try {
                scheduler.runTask(plugin, () -> {
                    if (throwable != null) {
                        plugin.getLogger().log(Level.SEVERE, "Economy command failed", throwable);
                        messages.send(sender, "general.database-error");

                        return;
                    }

                    callback.accept(result);
                });

            } catch (IllegalPluginAccessException ignored) {}
        });
    }

    /**
     * Returns matching online player names for tab completion.
     *
     * <p>Matching is case-insensitive and results are sorted
     * alphabetically without regard to case.</p>
     *
     * @param input the partially entered player name
     * @return an immutable list of matching online player names
     */
    public List<String> completePlayers(String input) {
        String prefix = input.toLowerCase(Locale.ROOT);

        return plugin.getServer().getOnlinePlayers().stream().map(Player::getName).filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }
}