package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.model.EconomyTransaction.AccountChange;
import com.github.spacemex.libreeconomy.service.BankingService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class BankCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of(
            "balance",
            "deposit",
            "withdraw",
            "transfer",
            "history"
    );

    private final CommandContext context;
    private final BankingService banking;

    public BankCommand(CommandContext context, BankingService banking) {
        this.context = context;
        this.banking = banking;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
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

    private void showBalance(Player player) {
        context.complete(player, banking.getAccountAsync(player.getUniqueId()), account -> {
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

                context.messages.send(player, "bank.balance.account",
                        "account", displayName(type), "balance", context.currency.format(balance));
            }
        });
    }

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

            context.messages.send(player, "bank.transfer.success", "amount", context.currency.format(amount),
                    "source", displayName(source), "destination", displayName(destination));
        });
    }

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
            if (transactions.isEmpty()) {
                context.messages.send(player, "bank.history.empty");
                return;
            }

            context.messages.send(player, "bank.history.header", "account", filter == null ?
                    "All Accounts" : displayName(filter));

            for (var transaction : transactions) {
                context.messages.send(player, "bank.history.entry", "type",
                        transaction.type().name(), "amount", context.currency.format(transaction.amount()), "date",
                        transaction.createdAt().toString());
                showAccountChange(player, playerId, transaction.source(), filter);
                showAccountChange(player, playerId, transaction.destination(), filter);
            }
        });
    }

    private void showAccountChange(Player player, UUID playerId, AccountChange change, AccountType filter) {
        if (change == null || !playerId.equals(change.playerId())) {
            return;
        }

        if (filter != null && change.accountType() != filter) {
            return;
        }

        context.messages.send(player, "bank.history.change", "account", displayName(change.accountType()),
                "before", context.currency.format(change.balanceBefore()), "after", context.currency.format(change.balanceAfter()));
    }

    private AccountType parseAccount(CommandSender sender, String input) {
        try {
            return AccountType.valueOf(input.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            context.messages.send(sender, "bank.invalid-account", "account", input);
            return null;
        }
    }

    private String displayName(AccountType type) {
        return switch (type) {
            case WALLET -> "Wallet";
            case CHECKING -> "Checking";
            case SAVINGS -> "Savings";
        };
    }

    private void sendUsage(CommandSender sender) {
        context.messages.send(sender, "usage.bank");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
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
            return completeAccounts(args[2], true, false).stream().filter(name ->
                    !name.equalsIgnoreCase(args[1])).toList();
        }

        return List.of();
    }

    private List<String> completeAccounts(String input, boolean includeWallet, boolean includeDisabled) {
        var accounts = Arrays.stream(AccountType.values()).filter(type -> includeDisabled || banking.isAccountEnabled(type))
                .filter(type -> includeWallet || type != AccountType.WALLET)
                .map(type -> type.name().toLowerCase(Locale.ROOT)).toList();

        return filter(accounts, input);
    }

    private List<String> filter(List<String> values, String input) {
        String prefix = input.toLowerCase(Locale.ROOT);
        return values.stream().filter(value -> value.startsWith(prefix)).toList();
    }
}