package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.service.PaymentService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class PayCommand implements TabExecutor {

    private static final String PREFERENCES_PERMISSION = "libre-economy.command.pay.preferences";

    private static final List<String> PREFERENCE_COMMANDS = List.of(
            "toggle",
            "ignore",
            "unignore",
            "ignored",
            "settings",
            "account"
    );

    private static final int PAGE_SIZE = 10;

    private final CommandContext context;
    private final PaymentService payments;

    public PayCommand(CommandContext context, PaymentService payments) {
        this.context = context;
        this.payments = payments;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            context.messages.send(sender, "general.player-only");
            return true;
        }

        if (args.length == 0) {
            sendUsage(player);
            return true;
        }

        String action = args[0].toLowerCase(Locale.ROOT);

        if (PREFERENCE_COMMANDS.contains(action) && !context.requirePermission(sender, PREFERENCES_PERMISSION)) {
            return true;
        }

        switch (action) {
            case "send" -> {
                if (args.length != 3) {
                    sendUsage(player);
                    return true;
                }

                pay(player, args[1], args[2]);
            }
            case "toggle" -> {
                if (args.length != 1) {
                    sendUsage(player);
                    return true;
                }

                toggle(player);
            }

            case "ignore", "unignore" -> {
                if (args.length != 2) {
                    sendUsage(player);
                    return true;
                }

                setIgnored(player, args[1], action.equals("ignore"));
            }
            case "ignored" -> showIgnored(player, args);
            case "settings" -> {
                if (args.length != 1) {
                    sendUsage(player);
                    return true;
                }

                showSettings(player);
            }
            case "account" -> changePaymentAccount(player, args);
            default -> {
                if (args.length != 2) {
                    sendUsage(player);
                    return true;
                }

                pay(player, args[0], args[1]);
            }
        }

        return true;
    }

    private void pay(Player player, String targetName, String input) {
        long amount;

        try {
            amount = context.parseAmount(input, false);
        } catch (IllegalArgumentException | ArithmeticException e) {
            context.messages.send(player, "general.invalid-amount");
            return;
        }

        var target = context.resolveTarget(player, targetName);

        if (target == null) {
            return;
        }

        UUID senderId = player.getUniqueId();
        String senderName = player.getName();

        if (senderId.equals(target.id())) {
            context.messages.send(player, "general.self-payment");
            return;
        }

        context.complete(player, payments.payAsync(senderId, target.id(), amount), result -> {
                    if (!result.isSuccess()) {
                        sendPaymentFailure(player, result);
                        return;
                    }

                    String formatted = context.currency.format(amount);

                    context.messages.send(player, "payment.sent", "player", target.name(), "amount", formatted);

                    var recipient = context.plugin.getServer().getPlayer(target.id());
                    if (recipient != null) {
                        context.messages.send(recipient, "payment.received", "player", senderName, "amount", formatted);
                    }
                }
        );
    }

    private void sendPaymentFailure(Player player, EconomyResult result) {
        var policy = payments.getPolicy();

        switch (result) {
            case PAYMENT_BELOW_MINIMUM ->
                    context.messages.send(player, "payment.minimum", "amount", context.currency.format(policy.minimumPayment()));
            case PAYMENT_ABOVE_MAXIMUM ->
                    context.messages.send(player, "payment.maximum", "amount", context.currency.format(policy.maximumPayment()));
            default -> context.messages.sendResult(player, result);
        }
    }

    private void toggle(Player player) {
        context.complete(player, payments.togglePaymentsAsync(player.getUniqueId()), result -> {
                    if (!result.isSuccess()) {
                        context.messages.sendResult(player, result.result());
                        return;
                    }

                    context.messages.send(player, result.acceptsPayments() ? "payment.toggle.enabled" : "payment.toggle.disabled");
                }
        );
    }

    private void setIgnored(Player player, String targetName, boolean ignored) {
        CommandContext.Target target = null;
        if (!ignored) {
            try {
                UUID id = UUID.fromString(targetName);
                target = new CommandContext.Target(id, targetName);
            } catch (IllegalArgumentException ignoredException) {
            }
        }

        if (target == null) {
            target = context.resolveTarget(player, targetName);
        }

        if (target == null) {
            return;
        }

        UUID targetId = target.id();
        String resolvedName = target.name();

        if (player.getUniqueId().equals(targetId)) {
            context.messages.send(player, "payment.ignore-self");

            return;
        }

        context.complete(player, payments.setIgnoredAsync(player.getUniqueId(), targetId, ignored), result -> {
                    if (!result.isSuccess()) {
                        context.messages.sendResult(player, result);
                        return;
                    }

                    context.messages.send(player, ignored ? "payment.ignore.added" : "payment.ignore.removed", "player", resolvedName);
                }
        );
    }

    private void showSettings(Player player) {
        context.complete(player, payments.getPreferencesAsync(player.getUniqueId()), optional -> {
                    if (optional.isEmpty()) {
                        context.messages.send(player, "result.account-not-found");
                        return;
                    }

                    var preferences = optional.get();
                    var policy = payments.getPolicy();

                    boolean accepts = !policy.allowPlayerToggle() || preferences.acceptsPayments();

                    context.messages.send(player, "payment.settings.header");
                    context.messages.send(player, "payment.settings.accepting", "status", status(accepts));
                    context.messages.send(player, "payment.settings.ignored-count", "count", Integer.toString(preferences.ignoredPlayers().size()));
                    context.messages.send(player, "payment.settings.ignore-enforcement", "status", status(policy.honorIgnoredList()));
                    context.messages.send(player, "payment.settings.source", "account", preferences.paymentAccount().name());
                }
        );
    }

    private void showIgnored(Player player, String[] args) {
        if (args.length > 2) {
            sendUsage(player);
            return;
        }

        int page;

        try {
            page = args.length == 2 ? Integer.parseInt(args[1]) : 1;

            if (page < 1) {
                throw new IllegalArgumentException();
            }

        } catch (IllegalArgumentException e) {
            context.messages.send(player, "payment.ignore.invalid-page");
            return;
        }

        context.complete(player, payments.getPreferencesAsync(player.getUniqueId()), optional -> {
                    if (optional.isEmpty()) {
                        context.messages.send(player, "result.account-not-found");
                        return;
                    }

                    List<UUID> ignored = optional.get().ignoredPlayers();

                    if (ignored.isEmpty()) {
                        context.messages.send(player, "payment.ignore.empty");
                        return;
                    }

                    int pages = (int) Math.ceil(ignored.size() / (double) PAGE_SIZE);

                    if (page > pages) {
                        context.messages.send(player, "payment.ignore.invalid-page");
                        return;
                    }

                    int start = (page - 1) * PAGE_SIZE;
                    int end = start + Math.min(PAGE_SIZE, ignored.size() - start);

                    context.messages.send(player, "payment.ignore.header", "page", Integer.toString(page), "pages", Integer.toString(pages));

                    for (UUID id : ignored.subList(start, end)) {
                        var offline = context.plugin.getServer().getOfflinePlayer(id);

                        String name = offline.getName();

                        context.messages.send(player, "payment.ignore.entry", "player", name == null ? id.toString() : name);
                    }
                }
        );
    }

    private String status(boolean enabled) {
        return context.messages.getRaw(enabled ? "payment.status.enabled" : "payment.status.disabled");
    }

    private void sendUsage(Player player) {
        context.messages.send(player, "usage.pay");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player)) {
            return List.of();
        }

        boolean preferences = sender.hasPermission(PREFERENCES_PERMISSION);

        if (args.length == 1) {
            List<String> options = new ArrayList<>(context.completePlayers(args[0]));

            options.removeIf(name -> name.equalsIgnoreCase(sender.getName()));

            options.add("send");

            if (preferences) {
                options.addAll(PREFERENCE_COMMANDS);
            }

            String prefix = args[0].toLowerCase(Locale.ROOT);
            return options.stream().filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix)).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }

        if (args.length == 2) {
            String action = args[0].toLowerCase(Locale.ROOT);
            boolean playerTarget = action.equals("send") || (preferences && (action.equals("ignore") || action.equals("unignore")));
            if (playerTarget) {
                return context.completePlayers(args[1]).stream().filter(name -> !name.equalsIgnoreCase(sender.getName())).toList();
            }
            if (preferences && action.equals("account")) {

                String prefix = args[1].toLowerCase(Locale.ROOT);

                return payments.getPolicy()
                        .selectableAccounts()
                        .stream()
                        .map(type -> type.name().toLowerCase(Locale.ROOT))
                        .filter(name -> name.startsWith(prefix))
                        .toList();
            }
        }

        return List.of();
    }

    private void changePaymentAccount(
            Player player,
            String[] args
    ) {

        if (args.length == 1) {
            showSettings(player);
            return;
        }

        if (args.length != 2) {
            sendUsage(player);
            return;
        }

        AccountType type;

        try {

            type = AccountType.valueOf(
                    args[1].toUpperCase(Locale.ROOT)
            );

        } catch (IllegalArgumentException e) {

            context.messages.send(
                    player,
                    "bank.invalid-account",
                    "account", args[1]
            );

            return;
        }

        context.complete(
                player,

                payments.setPaymentAccountAsync(
                        player.getUniqueId(),
                        type
                ),

                result -> {

                    if (!result.isSuccess()) {

                        context.messages.sendResult(
                                player,
                                result
                        );

                        return;
                    }

                    context.messages.send(
                            player,
                            "payment.account.changed",
                            "account", type.name()
                    );
                }
        );
    }
}