package com.github.spacemex.libreeconomy.gui;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.model.EconomyTransaction;
import com.github.spacemex.libreeconomy.model.PlayerAccount;
import com.github.spacemex.libreeconomy.service.BankingService;
import com.github.spacemex.libreeconomy.service.PaymentService;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Messages;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.math.BigInteger;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;

public final class BankGui implements Listener, AutoCloseable {
    private static final String BANK = "libre-economy.command.bank";
    private static final String PAY = "libre-economy.command.pay";
    private static final String PREF = PAY + ".preferences";
    private final LibreEconomy plugin;
    private final BankingService banking;
    private final PaymentService payments;
    private final Messages messages;
    private final CurrencyFormat currency;
    private final GuiLayouts layouts;
    private final GuiManager gui;
    private final Set<UUID> inFlight = new HashSet<>();
    private final Map<UUID, Pending> pending = new HashMap<>();
    private boolean closed;

    private record Transfer(AccountType source, AccountType destination, AccountType back) {
    }

    private record Pending(Transfer transfer, long created) {
    }

    public BankGui(LibreEconomy plugin, Messages messages) throws Exception {
        this.plugin = plugin;
        this.messages = messages;
        banking = plugin.getBankingService();
        payments = plugin.getPaymentService();
        currency = CurrencyFormat.fromConfig(plugin.getConfig());
        layouts = new GuiLayouts(plugin);
        gui = new GuiManager(plugin);
        plugin.getServer().getPluginManager().registerEvents(gui, plugin);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private boolean permitted(Player player) {
        if (player.hasPermission(BANK)) return true;
        messages.send(player, "general.no-permission");
        return false;
    }

    private boolean canSettings(Player player) {
        return player.hasPermission(PAY) && player.hasPermission(PREF);
    }

    private boolean enabled(AccountType type) {
        return banking.isAccountEnabled(type);
    }

    private AccountType other(AccountType type) {
        return type == AccountType.CHECKING ? AccountType.SAVINGS : AccountType.CHECKING;
    }

    public void open(Player player) {
        if (closed || !permitted(player)) return;
        pending.remove(player.getUniqueId());
        loadAccount(player, "main", Map.of(), (menu, account) -> {
            var values = balances(account);
            render(player, menu, "main", values,
                    b -> switch (b.action()) {
                        case "CHECKING" -> enabled(AccountType.CHECKING);
                        case "SAVINGS" -> enabled(AccountType.SAVINGS);
                        case "SETTINGS" -> canSettings(player);
                        default -> true;
                    }, b -> {
                        if (!permitted(player)) return;
                        switch (b.action()) {
                            case "CHECKING" -> openAccount(player, AccountType.CHECKING);
                            case "SAVINGS" -> openAccount(player, AccountType.SAVINGS);
                            case "HISTORY" -> openHistory(player);
                            case "SETTINGS" -> openSettings(player);
                            case "REFRESH" -> open(player);
                            case "CLOSE" -> player.closeInventory();
                        }
                    });
        });
    }

    private Map<String, String> balances(PlayerAccount account) {
        Map<String, String> values = new HashMap<>();
        for (AccountType type : AccountType.values()) {
            values.put(type.name().toLowerCase(Locale.ROOT), enabled(type)
                    ? currency.format(account.getBalance(type)) : messages.getRaw("gui.disabled"));
        }
        // BigInteger handles even the full signed-long range safely.
        var debt = BigInteger.valueOf(account.checkingBalance()).negate().max(BigInteger.ZERO);
        var debtText = new java.math.BigDecimal(debt, 2).toPlainString();
        values.put("debt", debt.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) <= 0
                ? currency.format(debt.longValueExact()) : debtText);
        return values;
    }

    private void openAccount(Player player, AccountType type) {
        if (!enabled(type)) {
            messages.send(player, "result.account-disabled");
            return;
        }
        loadAccount(player, "account", Map.of("account", type.name()), (menu, account) -> {
            var values = balances(account);
            values.put("account", type.name());
            values.put("balance", currency.format(account.getBalance(type)));
            render(player, menu, "account", values,
                    b -> !b.action().equals("OTHER_BANK") || enabled(other(type)), b -> {
                        if (!permitted(player)) return;
                        switch (b.action()) {
                            case "DEPOSIT" -> openAmount(player, new Transfer(AccountType.WALLET, type, type));
                            case "WITHDRAW" -> openAmount(player, new Transfer(type, AccountType.WALLET, type));
                            case "OTHER_BANK" -> openAmount(player, new Transfer(type, other(type), type));
                            case "MAIN" -> open(player);
                            case "CLOSE" -> player.closeInventory();
                        }
                    });
        });
    }

    private void openAmount(Player player, Transfer transfer) {
        Map<String, String> values = Map.of("source", transfer.source().name(), "destination", transfer.destination().name());
        loadAccount(player, "amount", values, (menu, account) -> {
            var placeholders = balances(account);
            placeholders.putAll(values);
            render(player, menu, "amount", placeholders, b -> true, b -> {
                if (!permitted(player)) return;
                switch (b.action()) {
                    case "AMOUNT" -> execute(player, menu, transfer, b.amount());
                    case "CUSTOM" -> {
                        if (inFlight.contains(player.getUniqueId())) {
                            messages.send(player, "gui.busy");
                            return;
                        }
                        pending.put(player.getUniqueId(), new Pending(transfer, System.nanoTime()));
                        player.closeInventory();
                        messages.send(player, "gui.custom-prompt", "source", transfer.source().name(), "destination", transfer.destination().name());
                    }
                    case "BACK" -> openAccount(player, transfer.back());
                    case "MAIN" -> open(player);
                    case "CLOSE" -> player.closeInventory();
                }
            });
        });
    }

    // Called from BankCommand on the server thread after strict monetary parsing.
    public void submitCustom(Player player, long amount) {
        if (closed || !permitted(player)) return;
        UUID id = player.getUniqueId();
        Pending selection = pending.get(id);
        if (selection == null || System.nanoTime() - selection.created() >= Duration.ofMinutes(1).toNanos()) {
            pending.remove(id);
            messages.send(player, "gui.no-pending");
            return;
        }
        if (amount <= 0) {
            messages.send(player, "general.invalid-amount");
            return;
        }
        if (inFlight.contains(id)) {
            messages.send(player, "gui.busy");
            return;
        }
        pending.remove(id);
        execute(player, null, selection.transfer(), amount);
    }

    public void cancelCustom(Player player) {
        if (closed || !permitted(player)) return;
        pending.remove(player.getUniqueId());
        messages.send(player, "gui.cancelled");
    }

    private void execute(Player player, GuiManager.Menu menu, Transfer transfer, long amount) {
        operate(player, menu, () -> banking.transferAsync(player.getUniqueId(), transfer.source(), transfer.destination(), amount), result -> {
            if (!result.isSuccess()) {
                messages.sendResult(player, result);
                return;
            }
            messages.send(player, "bank.transfer.success", "amount", currency.format(amount),
                    "source", transfer.source().name(), "destination", transfer.destination().name());
            if (menu != null && gui.isCurrent(player, menu)) openAccount(player, transfer.back());
        });
    }

    private void openHistory(Player player) {
        var menu = gui.open(player, layouts.get("history"), Map.of("page", "1", "pages", "?"));
        loading(player, menu, "history");
        finish(banking.getHistoryAsync(player.getUniqueId(), null, 100), (transactions, error) -> {
            if (!gui.isCurrent(player, menu)) return;
            if (error != null) {
                failed(player, menu, error);
                return;
            }
            if (!player.hasPermission(BANK)) {
                player.closeInventory();
                return;
            }
            showHistory(player, menu, transactions, 0);
        });
    }

    private void showHistory(Player player, GuiManager.Menu menu, List<EconomyTransaction> transactions, int page) {
        var layout = layouts.get("history");
        int size = layout.entrySlots().size();
        int pages = Math.max(1, (transactions.size() + size - 1) / size);
        var values = Map.of("page", Integer.toString(page + 1), "pages", Integer.toString(pages));
        render(player, menu, "history", values, b -> switch (b.action()) {
            case "PREVIOUS" -> page > 0;
            case "NEXT" -> page + 1 < pages;
            default -> true;
        }, b -> {
            if (!permitted(player)) return;
            switch (b.action()) {
                case "PREVIOUS", "NEXT" -> {
                    int next = page + (b.action().equals("NEXT") ? 1 : -1);
                    var nextMenu = gui.open(player, layout, Map.of("page", Integer.toString(next + 1), "pages", Integer.toString(pages)));
                    showHistory(player, nextMenu, transactions, next);
                }
                case "MAIN" -> open(player);
                case "CLOSE" -> player.closeInventory();
            }
        });
        int start = page * size;
        for (int i = 0; i < size && start + i < transactions.size(); i++) {
            var tx = transactions.get(start + i);
            var entry = Map.of("type", tx.type().name(), "amount", currency.format(tx.amount()),
                    "date", tx.createdAt().toString(), "source-change", change(player.getUniqueId(), tx.source()),
                    "destination-change", change(player.getUniqueId(), tx.destination()), "reason", tx.context().reason());
            gui.put(player, menu, layout.entrySlots().get(i), layout.entry(), entry, null);
        }
        if (transactions.isEmpty()) messages.send(player, "bank.history.empty");
    }

    private String change(UUID owner, EconomyTransaction.AccountChange change) {
        if (change == null || !owner.equals(change.playerId())) return messages.getRaw("gui.not-applicable");
        return change.accountType().name() + ": " + currency.format(change.balanceBefore()) + " -> " + currency.format(change.balanceAfter());
    }

    private void openSettings(Player player) {
        if (!canSettings(player)) {
            messages.send(player, "general.no-permission");
            return;
        }
        var menu = gui.open(player, layouts.get("settings"), Map.of());
        loading(player, menu, "settings");
        finish(payments.getPreferencesAsync(player.getUniqueId()), (optional, error) -> {
            if (!gui.isCurrent(player, menu)) return;
            if (error != null) {
                failed(player, menu, error);
                return;
            }
            if (!player.hasPermission(BANK) || !canSettings(player)) {
                player.closeInventory();
                return;
            }
            if (optional.isEmpty()) {
                messages.send(player, "result.account-not-found");
                player.closeInventory();
                return;
            }
            var preferences = optional.get();
            var policy = payments.getPolicy();
            var values = Map.of("accepting", status(!policy.allowPlayerToggle() || preferences.acceptsPayments()),
                    "ignored-count", Integer.toString(preferences.ignoredPlayers().size()),
                    "ignore-enforcement", status(policy.honorIgnoredList()), "source", preferences.paymentAccount().name());
            render(player, menu, "settings", values, b -> !b.action().equals("TOGGLE") || policy.allowPlayerToggle(), b -> {
                if (!permitted(player)) return;
                switch (b.action()) {
                    case "TOGGLE" -> {
                        if (!canSettings(player)) {
                            messages.send(player, "general.no-permission");
                            return;
                        }
                        operate(player, menu, () -> payments.togglePaymentsAsync(player.getUniqueId()), result -> {
                            if (!result.isSuccess()) {
                                messages.sendResult(player, result.result());
                                return;
                            }
                            messages.send(player, result.acceptsPayments() ? "payment.toggle.enabled" : "payment.toggle.disabled");
                            if (gui.isCurrent(player, menu)) openSettings(player);
                        });
                    }
                    case "MAIN" -> open(player);
                    case "CLOSE" -> player.closeInventory();
                    case "CHANGE_SOURCE" -> {

                        if (!canSettings(player)) {

                            messages.send(
                                    player,
                                    "general.no-permission"
                            );

                            return;
                        }

                        var accounts = policy.selectableAccounts();

                        if (accounts.isEmpty()) {

                            messages.sendResult(
                                    player,
                                    EconomyResult.PREFERENCE_DISABLED
                            );

                            return;
                        }

                        int index = accounts.indexOf(
                                preferences.paymentAccount()
                        );

                        AccountType next = accounts.get(
                                (index + 1) % accounts.size()
                        );

                        operate(
                                player,
                                menu,

                                () -> payments.setPaymentAccountAsync(
                                        player.getUniqueId(),
                                        next
                                ),

                                result -> {

                                    if (!result.isSuccess()) {

                                        messages.sendResult(
                                                player,
                                                result
                                        );

                                        return;
                                    }

                                    messages.send(
                                            player,
                                            "payment.account.changed",
                                            "account", next.name()
                                    );

                                    if (gui.isCurrent(player, menu)) {
                                        openSettings(player);
                                    }
                                }
                        );
                    }
                }
            });
        });
    }

    private String status(boolean value) {
        return messages.getRaw(value ? "payment.status.enabled" : "payment.status.disabled");
    }

    private void loadAccount(Player player, String name, Map<String, String> values, BiConsumer<GuiManager.Menu, PlayerAccount> callback) {
        var menu = gui.open(player, layouts.get(name), values);
        loading(player, menu, name);
        finish(banking.getAccountAsync(player.getUniqueId()), (optional, error) -> {
            if (!gui.isCurrent(player, menu)) return;
            if (error != null) {
                failed(player, menu, error);
                return;
            }
            if (!player.hasPermission(BANK)) {
                player.closeInventory();
                return;
            }
            if (optional.isEmpty()) {
                messages.send(player, "result.account-not-found");
                player.closeInventory();
                return;
            }
            callback.accept(menu, optional.get());
        });
    }

    private void loading(Player player, GuiManager.Menu menu, String name) {
        menu.setBusy(true);
        var layout = layouts.get(name);
        gui.clear(menu, layout, Map.of());
        gui.put(player, menu, layout.size() / 2,
                new GuiLayouts.Item(org.bukkit.Material.CLOCK, messages.getRaw("gui.loading"), List.of(), "", null), Map.of(), null);
    }

    private void render(Player player, GuiManager.Menu menu, String name, Map<String, String> values,
                        Predicate<GuiLayouts.Button> visible, Consumer<GuiLayouts.Button> action) {
        if (!gui.isCurrent(player, menu)) return;
        var layout = layouts.get(name);
        gui.clear(menu, layout, values);
        for (var button : layout.buttons()) {
            if (!visible.test(button)) continue;
            var placeholders = new HashMap<>(values);
            if (button.action().equals("AMOUNT")) placeholders.put("amount", currency.format(button.amount()));
            gui.put(player, menu, button.slot(), button.item(), placeholders,
                    button.action().equals("NONE") ? null : () -> action.accept(button));
        }
        menu.setBusy(false);
    }

    private <T> void operate(Player player, GuiManager.Menu menu, Supplier<CompletableFuture<T>> operation, Consumer<T> success) {
        UUID id = player.getUniqueId();
        if (!inFlight.add(id)) {
            messages.send(player, "gui.busy");
            return;
        }
        if (menu != null) menu.setBusy(true);
        try {
            finish(operation.get(), (result, error) -> {
                inFlight.remove(id);
                if (menu != null) menu.setBusy(false);
                if (error != null) {
                    failed(player, menu, error);
                    return;
                }
                if (player.isOnline()) success.accept(result);
            });
        } catch (RuntimeException e) {
            inFlight.remove(id);
            if (menu != null) menu.setBusy(false);
            failed(player, menu, e);
        }
    }

    private <T> void finish(CompletableFuture<T> future, BiConsumer<T, Throwable> callback) {
        future.whenComplete((value, error) -> {
            try {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!closed) callback.accept(value, error);
                });
            } catch (IllegalPluginAccessException ignored) { /* Plugin shutting down. */ }
        });
    }

    private void failed(Player player, GuiManager.Menu menu, Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "Bank GUI operation failed", error);
        if (player.isOnline()) {
            messages.send(player, "general.database-error");
            if (menu != null && gui.isCurrent(player, menu)) player.closeInventory();
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    @Override
    public void close() {
        closed = true;
        pending.clear();
        inFlight.clear();
        gui.close();
    }
}
