package com.github.spacemex.libreeconomy.command;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

import java.util.List;

public final class BalanceCommand implements TabExecutor {

    private final CommandContext context;

    public BalanceCommand(CommandContext context) {
        this.context = context;
    }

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

            String balance = context.currency.format(account.get().balance());

            context.messages.send(sender, self ? "balance.self" : "balance.other", "player", target.name(), "balance", balance);
        });

        return true;
    }

    @Override
    public List<String> onTabComplete(@NonNull CommandSender sender, @NonNull Command command, @NonNull String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission("libre-economy.command.balance.others")) {
            return context.completePlayers(args[0]);
        }

        return List.of();
    }
}