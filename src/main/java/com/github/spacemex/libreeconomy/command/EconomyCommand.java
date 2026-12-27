package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class EconomyCommand implements TabExecutor {

    private static final String PERMISSION = "libre-economy.command.eco.";
    private static final List<String> SUBCOMMANDS = List.of("give", "take", "set", "reset", "debt", "forgive");
    private final CommandContext context;


    public EconomyCommand(CommandContext context) {
        this.context = context;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length < 2) {
            context.messages.send(sender, "usage.eco");
            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);

        if (!SUBCOMMANDS.contains(action)) {
            context.messages.send(sender, "usage.eco");
            return true;
        }

        if (!context.requirePermission(sender, PERMISSION + action)) {
            return true;
        }

        if (action.equals("debt")) {
            if (args.length != 2) {
                context.messages.send(sender, "usage.eco");
                return true;
            }

            var target = context.resolveTarget(sender, args[1]);

            if (target == null) {
                return true;
            }

            context.complete(sender, context.economy.findAccountAsync(target.id()), account -> {
                if (account.isEmpty()) {
                    context.messages.send(sender, "result.account-not-found");
                    return;
                }

                long checking = account.get().checkingBalance();
                long debt = checking < 0 ? Math.negateExact(checking) : 0L;

                context.messages.send(sender, "admin.debt", "player", target.name(), "amount", context.currency.format(debt));
            });

            return true;
        }

        boolean reset = action.equals("reset");

        if (args.length != (reset ? 2 : 3)) {
            context.messages.send(sender, "usage.eco");
            return true;
        }

        long amount;

        try {
            amount = reset ? context.economy.getStartingBalance() : context.parseAmount(args[2], action.equals("set"));

        } catch (IllegalArgumentException | ArithmeticException e) {
            context.messages.send(sender, "general.invalid-amount");
            return true;
        }

        var target = context.resolveTarget(sender, args[1]);

        if (target == null) {
            return true;
        }

        String initiator = sender instanceof Player player ? player.getUniqueId().toString() : sender.getName();
        var transactionContext = new TransactionContext(TransactionContext.Origin.ADMIN, initiator, "Administrative command: "
                + action);

        CompletableFuture<EconomyResult> future = switch (action) {
            case "give" -> context.economy.depositAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            case "take" -> context.economy.withdrawAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            case "forgive" -> context.economy.forgiveDebtAsync(target.id(), amount, transactionContext);
            case "set", "reset" ->
                    context.economy.setBalanceAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            default -> throw new IllegalStateException("Unknown action: " + action);
        };

        context.complete(sender, future, result -> {
            if (!result.isSuccess()) {
                context.messages.sendResult(sender, result);
                return;
            }

            context.messages.send(sender, "admin." + action, "player", target.name(), "amount",
                    context.currency.format(amount));

            context.plugin.getLogger().info(
                    "[Admin] " + sender.getName() + " executed " + action + " for " + target.name()
                            + " (" + target.id() + ")" + " | Amount: " + context.currency.format(amount));
        });

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);

            return SUBCOMMANDS.stream().filter(action -> sender.hasPermission(PERMISSION + action))
                    .filter(action -> action.startsWith(prefix)).toList();
        }

        if (args.length == 2) {
            String action = args[0].toLowerCase(Locale.ROOT);

            if (SUBCOMMANDS.contains(action) && sender.hasPermission(PERMISSION + action)) {
                return context.completePlayers(args[1]);
            }
        }

        return List.of();
    }
}