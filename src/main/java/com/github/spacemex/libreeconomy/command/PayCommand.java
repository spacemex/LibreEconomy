package com.github.spacemex.libreeconomy.command;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.service.PaymentService;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Handles voluntary player payments and personal payment preferences.
 *
 * <p>Supports direct payments, incoming payment preferences,
 * ignored-player management, and payment account selection.</p>
 *
 * <p>Payment preference commands require an additional permission
 * beyond the base payment command permission.</p>
 *
 * <p>Monetary operations and persistent preference changes are
 * delegated to {@link PaymentService} for asynchronous execution.</p>
 *
 * @see CommandContext
 * @see PaymentService
 */
public final class PayCommand implements TabExecutor {

    /**
     * Additional permission required to inspect and modify
     * personal payment preferences.
     */
    private static final String PREFERENCES_PERMISSION = "libre-economy.command.pay.preferences";

    /**
     * Subcommands requiring the payment preferences permission.
     *
     * <p>These names are reserved during command routing.
     * Players whose names conflict with a reserved subcommand
     * can be targeted using the explicit send subcommand.</p>
     */
    private static final List<String> PREFERENCE_COMMANDS = List.of("toggle", "ignore", "unignore", "ignored", "settings", "account");

    /**
     * Maximum number of ignored-player entries displayed per page.
     */
    private static final int PAGE_SIZE = 10;

    private final CommandContext context;
    private final PaymentService payments;

    /**
     * Constructs the player payment command.
     *
     * @param context  the shared command context
     * @param payments the player payment service
     */
    public PayCommand(CommandContext context, PaymentService payments) {
        this.context = context;
        this.payments = payments;
    }

    /**
     * Routes player payment and payment preference commands.
     *
     * <p>Supports both direct player payments and the explicit
     * send subcommand.</p>
     *
     * <p>Preference-related actions require the payment preferences
     * permission. Non-player senders are rejected.</p>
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

    /**
     * Validates and submits a voluntary player payment.
     *
     * <p>Validates the monetary argument, resolves the recipient,
     * and prevents payments to the sender's own account.</p>
     *
     * <p>Payment policy enforcement, effective source account
     * selection, and monetary changes are handled by the payment
     * service and underlying repository.</p>
     *
     * <p>Successful payments notify the sender and, when available
     * on the local server, the recipient.</p>
     *
     * <p>Notifications display the requested gross payment amount,
     * which may differ from the net wallet credit after automatic
     * debt recovery.</p>
     *
     * @param player     the sending player
     * @param targetName the recipient's player name
     * @param input      the payment amount in major currency units
     */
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
        });
    }

    /**
     * Reports an unsuccessful payment to the sending player.
     *
     * <p>Minimum and maximum payment violations include their
     * configured monetary limits. Other failures use the standard
     * economy result messages.</p>
     *
     * @param player the player receiving the failure message
     * @param result the unsuccessful payment result
     */
    private void sendPaymentFailure(Player player, EconomyResult result) {
        var policy = payments.getPolicy();

        switch (result) {
            case PAYMENT_BELOW_MINIMUM -> context.messages.send(player, "payment.minimum", "amount", context.currency.format(policy.minimumPayment()));
            case PAYMENT_ABOVE_MAXIMUM -> context.messages.send(player, "payment.maximum", "amount", context.currency.format(policy.maximumPayment()));
            default -> context.messages.sendResult(player, result);
        }
    }

    /**
     * Toggles the player's incoming payment preference.
     *
     * <p>The new preference is persisted asynchronously.
     * A confirmation is displayed only when the operation succeeds.</p>
     *
     * @param player the preference owner
     */
    private void toggle(Player player) {
        context.complete(player, payments.togglePaymentsAsync(player.getUniqueId()), result -> {
            if (!result.isSuccess()) {
                context.messages.sendResult(player, result.result());

                return;
            }

            context.messages.send(player, result.acceptsPayments() ? "payment.toggle.enabled" : "payment.toggle.disabled");
        });
    }

    /**
     * Adds or removes a player from the payment ignore list.
     *
     * <p>Targets are normally resolved using known player names.
     * Removing an ignored player also supports direct UUID input,
     * allowing entries to be removed when player names are unavailable.</p>
     *
     * <p>Players cannot add or remove themselves as ignore targets.</p>
     *
     * @param player     the ignore list owner
     * @param targetName the target name, or UUID when removing an entry
     * @param ignored    true to add the restriction, false to remove it
     */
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
        });
    }

    /**
     * Displays the player's current payment settings.
     *
     * <p>Combines persisted preferences with the server's payment
     * policy to display effective incoming payment acceptance,
     * ignore enforcement, ignored-player count, and payment source.</p>
     *
     * <p>When individual acceptance preferences are disabled,
     * incoming payments are treated as enabled regardless of the
     * stored preference. Other payment restrictions may still apply.</p>
     *
     * @param player the preference owner
     */
    private void showSettings(Player player) {
        context.complete(player, payments.getPreferencesAsync(player.getUniqueId()), optional -> {
            if (!context.requirePermission(player, "libre-economy.command.pay") || !context.requirePermission(player, PREFERENCES_PERMISSION)) {
                return;
            }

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
        });
    }

    /**
     * Displays a page of the player's payment ignore list.
     *
     * <p>Page numbering starts at one. Each page contains at most
     * the configured number of ignored-player entries.</p>
     *
     * <p>The ignore list is retrieved asynchronously and paginated
     * in memory. Player names are resolved on the server thread.</p>
     *
     * <p>Unknown player names are represented using their UUIDs,
     * allowing those entries to be removed manually.</p>
     *
     * @param player the ignore list owner
     * @param args   the supplied command arguments, including an optional page
     */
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
            if (!context.requirePermission(player, "libre-economy.command.pay") || !context.requirePermission(player, PREFERENCES_PERMISSION)) {
                return;
            }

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
        });
    }

    /**
     * Retrieves the configured enabled or disabled status label.
     *
     * <p>The label is returned without the plugin message prefix
     * so it can be inserted into another formatted message.</p>
     *
     * @param enabled whether the represented setting is enabled
     * @return the formatted status label
     */
    private String status(boolean enabled) {
        return context.messages.getRaw(enabled ? "payment.status.enabled" : "payment.status.disabled");
    }

    /**
     * Sends the configured payment command usage.
     *
     * @param player the message recipient
     */
    private void sendUsage(Player player) {
        context.messages.send(player, "usage.pay");
    }

    /**
     * Provides player payment and preference command suggestions.
     *
     * <p>Online player suggestions exclude the executing player.
     * Preference subcommands are suggested only when the sender
     * possesses the corresponding permission.</p>
     *
     * <p>Payment account suggestions are restricted to account
     * types permitted by the current payment policy.</p>
     *
     * @param sender  the command sender
     * @param command the command being completed
     * @param alias   the command alias being used
     * @param args    the partially entered arguments
     * @return matching payment command suggestions
     */
    @Override
    public List<String> onTabComplete(@NonNull CommandSender sender, @NonNull Command command, @NonNull String alias, String @NonNull [] args) {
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

                return payments.getPolicy().selectableAccounts().stream().map(type -> type.name().toLowerCase(Locale.ROOT)).filter(name -> name.startsWith(prefix)).toList();
            }
        }

        return List.of();
    }

    /**
     * Displays or modifies the player's preferred payment account.
     *
     * <p>When no account argument is supplied, the current payment
     * settings are displayed instead.</p>
     *
     * <p>Account names are resolved case-insensitively. Account
     * availability and selection restrictions are enforced by
     * the payment service and underlying repository.</p>
     *
     * <p>Changing the payment account does not transfer funds
     * or modify existing account balances.</p>
     *
     * @param player the preference owner
     * @param args   the supplied command arguments
     */
    private void changePaymentAccount(Player player, String[] args) {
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
            type = AccountType.valueOf(args[1].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            context.messages.send(player, "bank.invalid-account", "account", args[1]);

            return;
        }

        context.complete(player, payments.setPaymentAccountAsync(player.getUniqueId(), type), result -> {
            if (!result.isSuccess()) {
                context.messages.sendResult(player, result);

                return;
            }

            context.messages.send(player, "payment.account.changed", "account", type.name());
        });
    }
}