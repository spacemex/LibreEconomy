package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Handles administrative economy commands.
 *
 * <p>Supports wallet funding, withdrawals, balance assignment,
 * balance resets, checking debt inspection, and debt forgiveness.</p>
 *
 * <p>Each subcommand requires its corresponding administrative
 * permission. Commands may be executed by players or other
 * authorized command senders.</p>
 *
 * <p>Monetary operations execute asynchronously and include
 * administrative audit metadata identifying the initiator
 * and requested action.</p>
 *
 * @see CommandContext
 * @see TransactionContext
 */
public final class EconomyCommand implements TabExecutor {

    /**
     * Prefix used to construct individual administrative
     * subcommand permission nodes.
     */
    private static final String PERMISSION = "libre-economy.command.eco.";

    /**
     * Supported administrative economy actions.
     */
    private static final List<String> SUBCOMMANDS = List.of("give", "take", "set", "reset", "debt", "forgive");

    private final CommandContext context;

    /**
     * Constructs the administrative economy command.
     *
     * @param context the shared command context
     */
    public EconomyCommand(CommandContext context) {
        this.context = context;
    }

    /**
     * Processes an administrative economy operation.
     *
     * <p>Validates the requested subcommand and its permission
     * before resolving the player target and monetary arguments.</p>
     *
     * <p>Give, take, set, and reset operations affect the wallet.
     * Debt inspection and forgiveness operate on checking debt.</p>
     *
     * <p>Reset uses the configured starting wallet balance.
     * Set permits a zero balance, while other amount-based
     * operations require positive amounts.</p>
     *
     * <p>Successful monetary operations are recorded with
     * administrative transaction metadata and logged to the
     * server console.</p>
     *
     * @param sender  the command sender
     * @param command the executed command
     * @param label   the command label used by the sender
     * @param args    the supplied command arguments
     * @return true because command usage and errors are handled internally
     */
    @Override
    public boolean onCommand(@NonNull CommandSender sender, @NonNull Command command, @NonNull String label, String[] args) {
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

                if (!context.requirePermission(sender, PERMISSION + "debt")) {
                    return;
                }

                long checking = account.get().checkingBalance();

                context.messages.send(sender, "admin.debt", "player", target.name(), "amount", context.currency.formatDebt(checking));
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
        var transactionContext = new TransactionContext(TransactionContext.Origin.ADMIN, initiator, "Administrative command: " + action);

        CompletableFuture<EconomyResult> future = switch (action) {
            case "give" -> context.economy.depositAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            case "take" -> context.economy.withdrawAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            case "forgive" -> context.economy.forgiveDebtAsync(target.id(), amount, transactionContext);
            case "set", "reset" -> context.economy.setBalanceAsync(target.id(), AccountType.WALLET, amount, transactionContext);
            default -> throw new IllegalStateException("Unknown action: " + action);
        };

        context.complete(sender, future, result -> {
            if (!result.isSuccess()) {
                context.messages.sendResult(sender, result);

                return;
            }

            context.messages.send(sender, "admin." + action, "player", target.name(), "amount", context.currency.format(amount));
            context.plugin.getLogger().info("[Admin] " + sender.getName() + " executed " + action + " for " + target.name() + " (" + target.id() + ")" + " | Amount: " + context.currency.format(amount));
        });

        return true;
    }

    /**
     * Provides permission-filtered administrative command suggestions.
     *
     * <p>Suggests authorized subcommands for the first argument
     * and matching online player names for the second argument
     * when the selected action is permitted.</p>
     *
     * @param sender  the command sender
     * @param command the command being completed
     * @param alias   the command alias being used
     * @param args    the partially entered arguments
     * @return matching authorized suggestions
     */
    @Override
    public List<String> onTabComplete(@NonNull CommandSender sender, @NonNull Command command, @NonNull String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);

            return SUBCOMMANDS.stream().filter(action -> sender.hasPermission(PERMISSION + action)).filter(action -> action.startsWith(prefix)).toList();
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