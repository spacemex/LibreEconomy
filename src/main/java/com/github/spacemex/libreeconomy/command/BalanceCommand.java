package com.github.spacemex.libreeconomy.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

import java.util.List;

/**
 * Handles wallet balance queries through the balance command.
 *
 * <p>Players may retrieve their own wallet balance without
 * specifying a target. Retrieving another player's balance
 * requires the additional balance.others permission.</p>
 *
 * <p>Console senders must specify a player target.</p>
 *
 * <p>Account retrieval occurs asynchronously and does not
 * automatically create missing economy accounts.</p>
 *
 * @see CommandContext
 */
public final class BalanceCommand implements TabExecutor {

    private final CommandContext context;

    /**
     * Constructs the wallet balance command.
     *
     * @param context the shared command context
     */
    public BalanceCommand(CommandContext context) {
        this.context = context;
    }

    /**
     * Processes a self-balance or targeted wallet balance query.
     *
     * <p>Validates argument count, sender type, and permission
     * requirements before asynchronously retrieving the target's
     * account snapshot.</p>
     *
     * @param sender  the command sender
     * @param command the executed command
     * @param label   the command label used by the sender
     * @param args    the supplied command arguments
     * @return true because command usage and errors are handled internally
     */
    @Override
    public boolean onCommand(@NonNull CommandSender sender, @NonNull Command command, @NonNull String label, String[] args) {
        if (args.length > 1) {
            context.messages.send(sender, "usage.balance");
            return true;
        }

        CommandContext.Target target;

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                context.messages.send(sender, "usage.balance");
                return true;
            }

            target = new CommandContext.Target(player.getUniqueId(), player.getName());

        } else {
            if (!context.requirePermission(sender, "libre-economy.command.balance.others")) {
                return true;
            }

            target = context.resolveTarget(sender, args[0]);

            if (target == null) {
                return true;
            }
        }

        boolean self = sender instanceof Player player && player.getUniqueId().equals(target.id());

        context.complete(sender, context.economy.findAccountAsync(target.id()), account -> {
            if (account.isEmpty()) {
                context.messages.send(sender, "result.account-not-found");
                return;
            }

            if (!context.requirePermission(sender, "libre-economy.command.balance")) {
                return;
            }

            if (args.length == 1 && !context.requirePermission(sender, "libre-economy.command.balance.others")) {
                return;
            }

            String balance = context.currency.format(account.get().balance());

            context.messages.send(sender, self ? "balance.self" : "balance.other", "player", target.name(), "balance", balance);
        });

        return true;
    }

    /**
     * Suggests online player names for targeted balance queries.
     *
     * <p>Suggestions are available only to senders possessing
     * the balance.others permission.</p>
     *
     * @param sender  the command sender
     * @param command the command being completed
     * @param alias   the command alias being used
     * @param args    the partially entered arguments
     * @return matching player names, or an empty list
     */
    @Override
    public List<String> onTabComplete(@NonNull CommandSender sender, @NonNull Command command, @NonNull String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission("libre-economy.command.balance.others")) {
            return context.completePlayers(args[0]);
        }

        return List.of();
    }
}