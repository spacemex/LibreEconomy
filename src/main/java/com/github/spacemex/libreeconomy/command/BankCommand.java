package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.model.EconomyTransaction.AccountChange;
import com.github.spacemex.libreeconomy.service.BankingService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Handles personal banking commands and banking GUI access.
 *
 * <p>Provides balance inspection, account deposits, withdrawals,
 * transfers, and transaction history.</p>
 *
 * <p>Executing the command without arguments opens the banking
 * GUI when available, otherwise displaying account balances.</p>
 *
 * <p>Banking commands operate exclusively on accounts belonging
 * to the executing player. Monetary operations are delegated
 * to {@link BankingService} for asynchronous execution.</p>
 *
 * @see CommandContext
 * @see BankingService
 */
public final class BankCommand implements TabExecutor {

    /**
     * Banking subcommands advertised through tab completion.
     *
     * <p>GUI-specific amount and cancel commands are intentionally
     * excluded from ordinary command suggestions.</p>
     */
    private static final List<String> SUBCOMMANDS = List.of("balance", "deposit", "withdraw", "transfer", "history");

    private final CommandContext context;
    private final BankingService banking;

    /**
     * Constructs the personal banking command.
     *
     * @param context the shared command context
     * @param banking the personal banking service
     */
    public BankCommand(CommandContext context, BankingService banking) {
        this.context = context;
        this.banking = banking;
    }

    /**
     * Routes personal banking commands to their corresponding handlers.
     *
     * <p>Only players may execute banking commands.</p>
     *
     * <p>Custom amount submission and cancellation are delegated
     * to the banking GUI when available.</p>
     *
     * @param sender  the command sender
     * @param command the executed command
     * @param label   the command label used by the sender
     * @param args    the supplied command arguments
     * @return true because command usage and errors are handled internally
     */
    @Override
    public boolean onCommand(@NonNull CommandSender sender, @NonNull Command command, @NonNull String label, String @NonNull [] args) {
        if (!(sender instanceof Player player)) {
            context.messages.send(sender, "general.player-only");
            return true;
        }

        if (args.length == 0) {
            var gui = context.plugin.getBankGui();

            if (gui == null) {
                showBalance(player);
            } else {
                gui.open(player);
            }

            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);

        switch (action) {
            case "balance" -> {
                if (args.length != 1) {
                    sendUsage(sender);

                    return true;
                }

                showBalance(player);
            }
            case "deposit" -> handleDeposit(player, args);
            case "withdraw" -> handleWithdrawal(player, args);
            case "transfer" -> handleTransfer(player, args);
            case "history" -> showHistory(player, args);
            case "amount" -> {
                if (args.length != 2) {

                    sendUsage(player);

                    return true;
                }
                var gui = context.plugin.getBankGui();

                if (gui == null) {

                    context.messages.send(player, "gui.unavailable");
                    return true;

                }

                long amount;

                try {
                    amount = context.parseAmount(args[1], false);
                } catch (IllegalArgumentException | ArithmeticException e) {
                    context.messages.send(player, "general.invalid-amount");

                    return true;
                }

                gui.submitCustom(player, amount);
            }
            case "cancel" -> {
                if (args.length != 1) {
                    sendUsage(player);

                    return true;
                }

                var gui = context.plugin.getBankGui();

                if (gui == null) {
                    context.messages.send(player, "gui.unavailable");

                    return true;
                }

                gui.cancelCustom(player);
            }
            default -> sendUsage(sender);
        }

        return true;
    }

    /**
     * Displays the player's enabled personal account balances.
     *
     * <p>Retrieves a single account snapshot asynchronously and
     * displays the balances of currently enabled account types.</p>
     *
     * @param player the account owner receiving the balance information
     */
    private void showBalance(Player player) {
        context.complete(player, banking.getAccountAsync(player.getUniqueId()), account -> {
            if (!context.requirePermission(player, "libre-economy.command.bank")) {
                return;
            }

            if (account.isEmpty()) {
                context.messages.send(player, "result.account-not-found");

                return;
            }

            context.messages.send(player, "bank.balance.header");

            for (AccountType type : AccountType.values()) {
                if (!banking.isAccountEnabled(type)) {
                    continue;
                }

                long balance = account.get().getBalance(type);

                context.messages.send(player, "bank.balance.account", "account", displayName(type), "balance", context.currency.format(balance));
            }
        });
    }

    /**
     * Handles a transfer from the player's wallet into another account.
     *
     * <p>Validates the argument count and destination account type
     * before delegating monetary validation and execution.</p>
     *
     * @param player the account owner
     * @param args   the supplied command arguments
     * @see #executeTransfer(Player, AccountType, AccountType, String)
     */
    private void handleDeposit(Player player, String[] args) {
        if (args.length != 3) {
            sendUsage(player);

            return;
        }

        AccountType destination = parseAccount(player, args[1]);

        if (destination == null) {
            return;
        }

        executeTransfer(player, AccountType.WALLET, destination, args[2]);
    }

    /**
     * Handles a transfer from a personal banking account into the wallet.
     *
     * <p>Validates the argument count and source account type
     * before delegating monetary validation and execution.</p>
     *
     * @param player the account owner
     * @param args   the supplied command arguments
     * @see #executeTransfer(Player, AccountType, AccountType, String)
     */
    private void handleWithdrawal(Player player, String[] args) {
        if (args.length != 3) {
            sendUsage(player);

            return;
        }

        AccountType source = parseAccount(player, args[1]);

        if (source == null) {
            return;
        }

        executeTransfer(player, source, AccountType.WALLET, args[2]);
    }

    /**
     * Handles a transfer between two personal account types.
     *
     * <p>Resolves both account types before delegating amount
     * validation and transaction execution.</p>
     *
     * @param player the account owner
     * @param args   the supplied command arguments
     */
    private void handleTransfer(Player player, String[] args) {
        if (args.length != 4) {
            sendUsage(player);

            return;
        }

        AccountType source = parseAccount(player, args[1]);

        if (source == null) {
            return;
        }

        AccountType destination = parseAccount(player, args[2]);

        if (destination == null) {
            return;
        }

        executeTransfer(player, source, destination, args[3]);
    }

    /**
     * Validates and submits a personal banking transfer.
     *
     * <p>Rejects transfers between identical account types
     * and invalid or non-positive monetary amounts.</p>
     *
     * <p>Account availability, available funds, overdraft rules,
     * and transaction consistency are enforced by the underlying
     * economy implementation.</p>
     *
     * <p>The transaction result is reported to the player
     * on the Minecraft server thread.</p>
     *
     * @param player      the account owner
     * @param source      the source account type
     * @param destination the destination account type
     * @param input       the monetary amount in major currency units
     */
    private void executeTransfer(Player player, AccountType source, AccountType destination, String input) {
        if (source == destination) {
            context.messages.sendResult(player, EconomyResult.SAME_ACCOUNT);

            return;
        }

        long amount;

        try {
            amount = context.parseAmount(input, false);
        } catch (IllegalArgumentException | ArithmeticException e) {
            context.messages.send(player, "general.invalid-amount");

            return;
        }

        CompletableFuture<EconomyResult> future = banking.transferAsync(player.getUniqueId(), source, destination, amount);

        context.complete(player, future, result -> {
            if (!result.isSuccess()) {
                context.messages.sendResult(player, result);

                return;
            }

            context.messages.send(player, "bank.transfer.success", "amount", context.currency.format(amount), "source", displayName(source), "destination", displayName(destination));
        });
    }

    /**
     * Displays the player's recent economy transaction history.
     *
     * <p>Retrieves up to ten transaction records, optionally
     * restricted to a specific account type.</p>
     *
     * <p>Historical records remain accessible for disabled
     * account types.</p>
     *
     * <p>Only account balance changes belonging to the requesting
     * player are displayed. Other participants' balances are
     * not exposed through this command.</p>
     *
     * @param player the player requesting transaction history
     * @param args   the supplied command arguments
     */
    private void showHistory(Player player, String[] args) {
        if (args.length > 2) {
            sendUsage(player);

            return;
        }

        AccountType filter = args.length == 2 ? parseAccount(player, args[1]) : null;

        if (args.length == 2 && filter == null) {
            return;
        }

        UUID playerId = player.getUniqueId();

        context.complete(player, banking.getHistoryAsync(playerId, filter, 10), transactions -> {
            if (!context.requirePermission(player, "libre-economy.command.bank")) {
                return;
            }

            if (transactions.isEmpty()) {
                context.messages.send(player, "bank.history.empty");

                return;
            }

            context.messages.send(player, "bank.history.header", "account", filter == null ? "All Accounts" : displayName(filter));

            for (var transaction : transactions) {
                context.messages.send(player, "bank.history.entry", "type", transaction.type().name(), "amount", context.currency.format(transaction.amount()), "date", transaction.createdAt().toString());

                showAccountChange(player, playerId, transaction.source(), filter);
                showAccountChange(player, playerId, transaction.destination(), filter);
            }
        });
    }

    /**
     * Displays an individual account change from a transaction record.
     *
     * <p>Ignores absent account changes, changes belonging to other
     * players, and changes outside the requested account filter.</p>
     *
     * @param player   the player receiving transaction information
     * @param playerId the requesting player's unique identifier
     * @param change   the account change, or null if absent
     * @param filter   the account filter, or null for all account types
     */
    private void showAccountChange(Player player, UUID playerId, AccountChange change, AccountType filter) {
        if (change == null || !playerId.equals(change.playerId())) {
            return;
        }

        if (filter != null && change.accountType() != filter) {
            return;
        }

        context.messages.send(player, "bank.history.change", "account", displayName(change.accountType()), "before", context.currency.format(change.balanceBefore()), "after", context.currency.format(change.balanceAfter()));
    }

    /**
     * Resolves a case-insensitive account type argument.
     *
     * <p>This method validates the account type name, not whether
     * the account type is currently enabled.</p>
     *
     * <p>Unrecognized account types produce a configured error message.</p>
     *
     * @param sender the sender receiving validation errors
     * @param input  the supplied account type name
     * @return the resolved account type, or null if invalid
     */
    private AccountType parseAccount(CommandSender sender, String input) {
        try {
            return AccountType.valueOf(input.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            context.messages.send(sender, "bank.invalid-account", "account", input);

            return null;
        }
    }

    /**
     * Returns the human-readable name of an account type.
     *
     * @param type the account type
     * @return the account display name
     */
    private String displayName(AccountType type) {
        return switch (type) {
            case WALLET -> "Wallet";
            case CHECKING -> "Checking";
            case SAVINGS -> "Savings";
        };
    }

    /**
     * Sends the configured personal banking command usage.
     *
     * @param sender the message recipient
     */
    private void sendUsage(CommandSender sender) {
        context.messages.send(sender, "usage.bank");
    }

    /**
     * Provides personal banking command suggestions.
     *
     * <p>Only players possessing the banking permission receive
     * banking command suggestions.</p>
     *
     * <p>Monetary operations suggest enabled account types.
     * History queries may also suggest disabled account types.</p>
     *
     * <p>Transfer destination suggestions exclude the selected
     * source account.</p>
     *
     * @param sender  the command sender
     * @param command the command being completed
     * @param alias   the command alias being used
     * @param args    the partially entered arguments
     * @return matching banking command suggestions
     */
    @Override
    public List<String> onTabComplete(@NonNull CommandSender sender, @NonNull Command command, @NonNull String alias, String @NonNull [] args) {
        if (!(sender instanceof Player) || !sender.hasPermission("libre-economy.command.bank")) {
            return List.of();
        }

        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }

        String action = args[0].toLowerCase(Locale.ROOT);

        if (args.length == 2) {
            return switch (action) {
                case "deposit", "withdraw" -> completeAccounts(args[1], false, false);
                case "transfer" -> completeAccounts(args[1], true, false);
                case "history" -> completeAccounts(args[1], true, true);
                default -> List.of();
            };
        }

        if (args.length == 3 && action.equals("transfer")) {
            return completeAccounts(args[2], true, false).stream().filter(name -> !name.equalsIgnoreCase(args[1])).toList();
        }

        return List.of();
    }

    /**
     * Generates account type suggestions using the supplied filters.
     *
     * @param input           the partially entered account name
     * @param includeWallet   whether wallet accounts should be suggested
     * @param includeDisabled whether disabled account types should be suggested
     * @return an immutable list of matching account type names
     */
    private List<String> completeAccounts(String input, boolean includeWallet, boolean includeDisabled) {
        var accounts = Arrays.stream(AccountType.values()).filter(type -> includeDisabled || banking.isAccountEnabled(type)).filter(type -> includeWallet || type != AccountType.WALLET).map(type -> type.name().toLowerCase(Locale.ROOT)).toList();

        return filter(accounts, input);
    }

    /**
     * Filters lowercase suggestion values by an input prefix.
     *
     * @param values the available suggestion values
     * @param input  the partially entered argument
     * @return an immutable list of matching suggestions
     */
    private List<String> filter(List<String> values, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);

        return values.stream().filter(value -> value.startsWith(prefix)).toList();
    }
}