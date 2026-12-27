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

public final class CommandContext {

    final LibreEconomy plugin;
    final EconomyService economy;
    final Messages messages;
    final CurrencyFormat currency;

    private final BukkitScheduler scheduler;

    public CommandContext(LibreEconomy plugin, Messages messages) {
        this.plugin = plugin;
        this.economy = plugin.getEconomyService();
        this.messages = messages;
        this.currency = CurrencyFormat.fromConfig(plugin.getConfig());
        this.scheduler = plugin.getServer().getScheduler();
    }

    public record Target(UUID id, String name) {}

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

    public Target resolveTarget(CommandSender sender, String name) {
        Target target = findTarget(name);

        if (target == null) {
            messages.send(sender, "general.player-not-found", "player", name);
        }

        return target;
    }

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

    public boolean requirePermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }

        messages.send(sender, "general.no-permission");

        return false;
    }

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

            } catch (IllegalPluginAccessException ignored) {
            }
        });
    }

    public List<String> completePlayers(String input) {
        String prefix = input.toLowerCase(Locale.ROOT);

        return plugin.getServer().getOnlinePlayers().stream().map(Player::getName)
                .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                .sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }
}