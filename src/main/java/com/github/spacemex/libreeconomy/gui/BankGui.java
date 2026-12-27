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

import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Provides configurable graphical menus for personal banking.
 *
 * <p>Supports account balances, deposits, withdrawals, personal
 * transfers, transaction history, and payment preferences.</p>
 *
 * <p>Inventory layouts and item presentation are supplied by
 * {@link GuiLayouts}, while inventory interactions are managed
 * by {@link GuiManager}.</p>
 *
 * <p>Database operations execute asynchronously through the
 * banking and payment services. Menu rendering and Bukkit
 * interactions execute on the server thread.</p>
 *
 * <p>Menu identity checks prevent stale database callbacks from
 * replacing or updating inventories that are no longer current.</p>
 *
 * <p>GUI-initiated mutations are coordinated per player to prevent
 * overlapping operations through this GUI.</p>
 *
 * @see BankingService
 * @see PaymentService
 * @see GuiManager
 * @see GuiLayouts
 */
public final class BankGui implements Listener, AutoCloseable {

    /**
     * Permission required to access personal banking menus.
     */
    private static final String BANK = "libre-economy.command.bank";
    /**
     * Base permission required to access payment functionality.
     */
    private static final String PAY = "libre-economy.command.pay";
    /**
     * Additional permission required to manage payment preferences.
     */
    private static final String PREF = PAY + ".preferences";

    private final LibreEconomy plugin;

    private final BankingService banking;
    private final PaymentService payments;

    private final Messages messages;
    private final CurrencyFormat currency;

    private final GuiLayouts layouts;
    private final GuiManager gui;

    /**
     * Players with a currently submitted GUI mutation.
     *
     * <p>Prevents overlapping banking and payment preference
     * operations initiated through this GUI instance.</p>
     *
     * <p>Access is confined to the server thread.</p>
     */
    private final Set<UUID> inFlight = new HashSet<>();
    /**
     * Pending custom transfer selections indexed by player UUID.
     *
     * <p>A selection records the source and destination accounts
     * while waiting for the player to submit a custom amount.</p>
     */
    private final Map<UUID, Pending> pending = new HashMap<>();

    private boolean closed;

    /**
     * Describes a personal banking transfer selected through the GUI.
     *
     * @param source      the source account type
     * @param destination the destination account type
     * @param back        the account menu used for return navigation
     */
    private record Transfer(AccountType source, AccountType destination, AccountType back) {}

    /**
     * Represents a pending custom monetary transfer.
     *
     * @param transfer   the selected transfer
     * @param created    monotonic creation timestamp in nanoseconds
     * @param permission the permission required by the originating button
     */
    private record Pending(Transfer transfer, long created, String permission) {}

    /**
     * Initializes the personal banking GUI.
     *
     * <p>Loads configurable menu layouts, initializes the shared
     * inventory manager, and registers the required event listeners.</p>
     *
     * @param plugin   the owning plugin instance
     * @param messages the configured message service
     * @throws Exception if GUI initialization or layout loading fails
     */
    public BankGui(LibreEconomy plugin, Messages messages) throws Exception {
        this.plugin = plugin;
        this.messages = messages;
        banking = plugin.getBankingService();
        payments = plugin.getPaymentService();
        currency = plugin.getEconomyConfig().currency();
        layouts = new GuiLayouts(plugin);
        gui = new GuiManager(plugin);
        plugin.getServer().getPluginManager().registerEvents(gui, plugin);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Checks whether a player may access personal banking.
     *
     * <p>Sends the configured permission error when access is denied.</p>
     *
     * @param player the player requesting access
     * @return true if the player possesses the banking permission
     */
    private boolean permitted(Player player) {
        if (player.hasPermission(BANK)) {
            return true;
        }

        messages.send(player, "general.no-permission");

        return false;
    }

    /**
     * Determines whether a player may access payment settings.
     *
     * <p>Requires both the base payment permission and the
     * additional payment preferences permission.</p>
     *
     * @param player the player being evaluated
     * @return true if both permissions are granted
     */
    private boolean canSettings(Player player) {
        return player.hasPermission(PAY) && player.hasPermission(PREF);
    }

    /**
     * Determines whether an account type is enabled.
     *
     * @param type the account type
     * @return true if the account type is enabled by server policy
     */
    private boolean enabled(AccountType type) {
        return banking.isAccountEnabled(type);
    }

    /**
     * Resolves the alternative personal banking account type.
     *
     * <p>Intended for navigation between checking and savings accounts,
     * rather than navigation from the wallet.</p>
     *
     * @param type the current banking account type
     * @return savings for checking, otherwise checking
     */
    private AccountType other(AccountType type) {
        return type == AccountType.CHECKING ? AccountType.SAVINGS : AccountType.CHECKING;
    }

    /**
     * Opens the main personal banking menu.
     *
     * <p>Clears any pending custom transfer selection and
     * asynchronously retrieves the player's account snapshot.</p>
     *
     * <p>Disabled banking account buttons and unauthorized payment
     * settings buttons are excluded from the rendered menu.</p>
     *
     * @param player the player opening the banking menu
     */
    public void open(Player player) {
        if (closed || !permitted(player)) {
            return;
        }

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

    /**
     * Constructs balance-related placeholders for GUI rendering.
     *
     * <p>Enabled account balances use the configured currency format.
     * Disabled accounts use the configured disabled label.</p>
     *
     * <p>Outstanding checking debt is represented as a non-negative
     * amount. Arbitrary-precision arithmetic prevents overflow when
     * converting the checking balance into a debt amount.</p>
     *
     * @param account the player account snapshot
     * @return a mutable map of formatted balance placeholders
     */
    private Map<String, String> balances(PlayerAccount account) {
        Map<String, String> values = new HashMap<>();

        for (AccountType type : AccountType.values()) {
            values.put(type.name().toLowerCase(Locale.ROOT), enabled(type) ? currency.format(account.getBalance(type)) : messages.getRaw("gui.disabled"));
        }

        values.put("debt", currency.formatDebt(account.checkingBalance()));

        return values;
    }

    /**
     * Opens the banking menu for a specific account type.
     *
     * <p>Rejects disabled account types before loading the menu.
     * Available actions include deposits, withdrawals, and transfers
     * to the alternative banking account when enabled.</p>
     *
     * @param player the account owner
     * @param type   the banking account being displayed
     */
    private void openAccount(Player player, AccountType type) {
        if (!enabled(type)) {
            messages.send(player, "result.account-disabled");

            return;
        }

        loadAccount(player, "account", Map.of("account", type.name()), (menu, account) -> {
            var values = balances(account);

            values.put("account", type.name());
            values.put("balance", currency.format(account.getBalance(type)));

            render(player, menu, "account", values, b -> !b.action().equals("OTHER_BANK") || enabled(other(type)), b -> {
                if (!permitted(player)) {
                    return;
                }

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

    /**
     * Opens the amount selection menu for a personal banking transfer.
     *
     * <p>Configured preset amounts submit the selected transfer directly.
     * Custom amount selection stores a pending transfer, closes the
     * inventory, and prompts the player for command-based input.</p>
     *
     * <p>Navigation actions allow the player to return to the
     * originating account menu or the main banking menu.</p>
     *
     * @param player   the account owner
     * @param transfer the selected transfer and return destination
     */
    private void openAmount(Player player, Transfer transfer) {
        Map<String, String> values = Map.of("source", transfer.source().name(), "destination", transfer.destination().name());

        loadAccount(player, "amount", values, (menu, account) -> {
            var placeholders = balances(account);

            placeholders.putAll(values);

            render(player, menu, "amount", placeholders, b -> true, b -> {
                if (!permitted(player)) {
                    return;
                }

                switch (b.action()) {
                    case "AMOUNT" -> execute(player, menu, transfer, b.amount());
                    case "CUSTOM" -> {
                        if (inFlight.contains(player.getUniqueId())) {
                            messages.send(player, "gui.busy");
                            return;

                        }

                        pending.put(player.getUniqueId(), new Pending(transfer, System.nanoTime(), b.item().permission()));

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

    /**
     * Submits a custom amount for a previously selected transfer.
     *
     * <p>Custom selections expire after one minute, measured
     * using monotonic elapsed time.</p>
     *
     * <p>Rejects missing or expired selections, non-positive amounts,
     * and players with another GUI mutation in progress.</p>
     *
     * <p>A valid selection is consumed before submitting the transfer.
     * Completion does not automatically reopen the banking GUI.</p>
     *
     * @param player the account owner
     * @param amount the requested amount in minor currency units
     */
    public void submitCustom(Player player, long amount) {
        if (closed || !permitted(player)) {
            return;
        }

        UUID id = player.getUniqueId();

        Pending selection = pending.get(id);

        if (selection == null || System.nanoTime() - selection.created() >= Duration.ofMinutes(1).toNanos()) {
            pending.remove(id);
            messages.send(player, "gui.no-pending");

            return;
        }

        if (!selection.permission().isBlank() && !player.hasPermission(selection.permission())) {
            pending.remove(id);
            messages.send(player, "general.no-permission");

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

    /**
     * Cancels the player's pending custom transfer selection.
     *
     * <p>Does not cancel a transfer that has already been submitted
     * to the underlying banking service.</p>
     *
     * @param player the account owner
     */
    public void cancelCustom(Player player) {
        if (closed || !permitted(player)) {
            return;
        }

        pending.remove(player.getUniqueId());
        messages.send(player, "gui.cancelled");
    }

    /**
     * Submits the selected personal banking transfer.
     *
     * <p>Uses the shared GUI operation handler to prevent overlapping
     * GUI mutations and coordinate asynchronous completion.</p>
     *
     * <p>Successful operations display a confirmation and return
     * to the originating account menu only when the original
     * inventory is still current.</p>
     *
     * @param player   the account owner
     * @param menu     the originating menu, or null for custom input
     * @param transfer the selected personal banking transfer
     * @param amount   the positive amount in minor currency units
     */
    private void execute(Player player, GuiManager.Menu menu, Transfer transfer, long amount) {
        operate(player, menu, () -> banking.transferAsync(player.getUniqueId(), transfer.source(), transfer.destination(), amount), result -> {
            if (!result.isSuccess()) {
                messages.sendResult(player, result);

                return;
            }

            messages.send(player, "bank.transfer.success", "amount", currency.format(amount), "source", transfer.source().name(), "destination", transfer.destination().name());

            if (menu != null && gui.isCurrent(player, menu)) {
                openAccount(player, transfer.back());
            }
        });
    }

    /**
     * Opens the player's transaction history menu.
     *
     * <p>Retrieves up to one hundred recent transaction records
     * asynchronously across all account types.</p>
     *
     * <p>Before displaying results, verifies that the menu remains
     * current and that the player retains banking permission.</p>
     *
     * @param player the player requesting transaction history
     */
    private void openHistory(Player player) {
        var menu = gui.open(player, layouts.get("history"), Map.of("page", "1", "pages", "?"));

        loading(player, menu, "history");

        finish(banking.getHistoryAsync(player.getUniqueId(), null, 100), (transactions, error) -> {
            if (!gui.isCurrent(player, menu)) {
                return;
            }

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

    /**
     * Renders a page of previously retrieved transaction records.
     *
     * <p>Pagination uses the history entry slots defined by the
     * configured layout. Navigation reuses the existing transaction
     * snapshot without performing another database query.</p>
     *
     * <p>Previous and next page buttons are displayed only when
     * their corresponding destination pages exist.</p>
     *
     * <p>Only balance changes belonging to the viewing player
     * are included in individual account change descriptions.</p>
     *
     * @param player       the player viewing transaction history
     * @param menu         the current history menu
     * @param transactions the retrieved transaction snapshot
     * @param page         the zero-based page index
     */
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
            if (!permitted(player)) {
                return;
            }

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
            var entry = Map.of("type", tx.type().name(), "amount", currency.format(tx.amount()), "date", tx.createdAt().toString(), "source-change", change(player.getUniqueId(), tx.source()), "destination-change",
                    change(player.getUniqueId(), tx.destination()), "reason", tx.context().reason());

            gui.put(player, menu, layout.entrySlots().get(i), layout.entry(), entry, null);
        }

        if (transactions.isEmpty()) {
            messages.send(player, "bank.history.empty");
        }
    }

    /**
     * Formats an account balance change for a history entry.
     *
     * <p>Absent changes and changes belonging to other players
     * are replaced with the configured not-applicable label.</p>
     *
     * <p>This prevents another participant's before-and-after
     * account balances from being displayed to the viewing player.</p>
     *
     * @param owner  the viewing player's unique identifier
     * @param change the account change, or null if absent
     * @return the formatted account change description
     */
    private String change(UUID owner, EconomyTransaction.AccountChange change) {
        if (change == null || !owner.equals(change.playerId())) {
            return messages.getRaw("gui.not-applicable");
        }

        return change.accountType().name() + ": " + currency.format(change.balanceBefore()) + " -> " + currency.format(change.balanceAfter());
    }

    /**
     * Opens the player's personal payment settings menu.
     *
     * <p>Retrieves payment preferences asynchronously and combines
     * them with the current server payment policy.</p>
     *
     * <p>Supports toggling incoming payment acceptance and cycling
     * through permitted payment account types.</p>
     *
     * <p>Preference changes are delegated to the payment service.
     * The menu is refreshed after successful operations only when
     * the original inventory remains current.</p>
     *
     * <p>Permission and menu identity checks are performed before
     * rendering asynchronously retrieved preferences.</p>
     *
     * @param player the preference owner
     */
    private void openSettings(Player player) {
        if (closed || !permitted(player)) {
            return;
        }

        if (!canSettings(player)) {
            messages.send(player, "general.no-permission");

            return;
        }

        var menu = gui.open(player, layouts.get("settings"), Map.of());

        loading(player, menu, "settings");

        finish(payments.getPreferencesAsync(player.getUniqueId()), (optional, error) -> {
            if (!gui.isCurrent(player, menu)) {
                return;
            }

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
            var values = Map.of("accepting", status(!policy.allowPlayerToggle() || preferences.acceptsPayments()), "ignored-count", Integer.toString(preferences.ignoredPlayers().size()),
                    "ignore-enforcement", status(policy.honorIgnoredList()), "source", preferences.paymentAccount().name());

            render(player, menu, "settings", values, b -> !b.action().equals("TOGGLE") || policy.allowPlayerToggle(), b -> {
                if (!permitted(player)) {
                    return;
                }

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

                            if (gui.isCurrent(player, menu)) {
                                openSettings(player);
                            }
                        });
                    }
                    case "MAIN" -> open(player);
                    case "CLOSE" -> player.closeInventory();
                    case "CHANGE_SOURCE" -> {
                        if (!canSettings(player)) {
                            messages.send(player, "general.no-permission");

                            return;
                        }

                        var accounts = policy.selectableAccounts();

                        if (accounts.isEmpty()) {
                            messages.sendResult(player, EconomyResult.PREFERENCE_DISABLED);

                            return;
                        }

                        int index = accounts.indexOf(preferences.paymentAccount());

                        AccountType next = accounts.get((index + 1) % accounts.size());

                        operate(player, menu, () -> payments.setPaymentAccountAsync(player.getUniqueId(), next), result -> {
                            if (!result.isSuccess()) {
                                messages.sendResult(player, result);

                                return;
                            }

                            messages.send(player, "payment.account.changed", "account", next.name());

                            if (gui.isCurrent(player, menu)) {
                                openSettings(player);
                            }
                        });
                    }
                }
            });
        });
    }

    /**
     * Retrieves a formatted status label for a boolean setting.
     *
     * @param value whether the represented setting is enabled
     * @return the configured status label without the message prefix
     */
    private String status(boolean value) {
        return messages.getRaw(value ? "payment.status.enabled" : "payment.status.disabled");
    }

    /**
     * Opens a menu and asynchronously retrieves its account data.
     *
     * <p>Displays a non-interactive loading state while waiting
     * for the account snapshot.</p>
     *
     * <p>The rendering callback is invoked on the server thread
     * only when the original menu remains current, the player
     * retains banking permission, and an account exists.</p>
     *
     * <p>Missing accounts and failed database operations are
     * reported without invoking the rendering callback.</p>
     *
     * @param player   the account owner
     * @param name     the menu layout identifier
     * @param values   initial placeholder replacement values
     * @param callback the account-aware menu rendering callback
     */
    private void loadAccount(Player player, String name, Map<String, String> values, BiConsumer<GuiManager.Menu, PlayerAccount> callback) {
        if (closed || !permitted(player)) {
            return;
        }

        var menu = gui.open(player, layouts.get(name), values);

        loading(player, menu, name);

        finish(banking.getAccountAsync(player.getUniqueId()), (optional, error) -> {
            if (!gui.isCurrent(player, menu)) {
                return;
            }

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

    /**
     * Places a menu into its non-interactive loading state.
     *
     * <p>Clears existing contents and actions, applies the configured
     * filler, and displays a loading indicator in the middle
     * of the inventory.</p>
     *
     * @param player the menu owner
     * @param menu   the menu being loaded
     * @param name   the menu layout identifier
     */
    private void loading(Player player, GuiManager.Menu menu, String name) {
        menu.setBusy(true);

        var layout = layouts.get(name);

        gui.clear(menu, layout, Map.of());
        gui.put(player, menu, layout.size() / 2, new GuiLayouts.Item(org.bukkit.Material.CLOCK, messages.getRaw("gui.loading"), List.of(), "", null), Map.of(), null);
    }

    /**
     * Renders the configured buttons for an inventory menu.
     *
     * <p>Existing contents and actions are cleared before rendering.
     * The visibility predicate determines which configured buttons
     * are included in the menu.</p>
     *
     * <p>Preset amount buttons receive an additional formatted
     * monetary placeholder. Buttons using the NONE action remain
     * non-interactive.</p>
     *
     * <p>Item-specific permissions are enforced by the inventory
     * manager. The menu becomes interactive after rendering completes.</p>
     *
     * @param player  the menu owner
     * @param menu    the inventory menu being rendered
     * @param name    the menu layout identifier
     * @param values  placeholder replacement values
     * @param visible predicate determining button visibility
     * @param action  handler for interactive button actions
     */
    private void render(Player player, GuiManager.Menu menu, String name, Map<String, String> values, Predicate<GuiLayouts.Button> visible, Consumer<GuiLayouts.Button> action) {
        if (!gui.isCurrent(player, menu)) {
            return;
        }

        var layout = layouts.get(name);

        gui.clear(menu, layout, values);

        for (var button : layout.buttons()) {
            if (!visible.test(button)) {
                continue;
            }

            var placeholders = new HashMap<>(values);

            if (button.action().equals("AMOUNT")) {
                placeholders.put("amount", currency.format(button.amount()));
            }

            gui.put(player, menu, button.slot(), button.item(), placeholders, button.action().equals("NONE") ? null : () -> action.accept(button));
        }

        menu.setBusy(false);
    }

    /**
     * Coordinates an asynchronous GUI-initiated mutation.
     *
     * <p>Reserves the player's operation state before obtaining
     * the future, preventing another GUI mutation from being
     * submitted for the same player.</p>
     *
     * <p>The originating menu is marked busy while the operation
     * is pending. Normal completion and execution failures release
     * the player's operation state.</p>
     *
     * <p>Completion handling executes on the server thread.
     * The supplied callback receives normally completed results,
     * including unsuccessful economy result values, provided
     * the player remains online.</p>
     *
     * <p>This guard applies only to operations submitted through
     * this GUI instance. Database transaction consistency is
     * enforced separately by the economy implementation.</p>
     *
     * @param player    the player initiating the operation
     * @param menu      the originating menu, or null when absent
     * @param operation supplier submitting the asynchronous operation
     * @param success   handler for normally completed results
     * @param <T>       the operation result type
     */
    private <T> void operate(Player player, GuiManager.Menu menu, Supplier<CompletableFuture<T>> operation, Consumer<T> success) {
        if (closed || !permitted(player)) {
            return;
        }

        UUID id = player.getUniqueId();

        if (!inFlight.add(id)) {
            messages.send(player, "gui.busy");

            return;
        }

        if (menu != null) {
            menu.setBusy(true);
        }

        try {
            finish(operation.get(), (result, error) -> {
                inFlight.remove(id);

                if (menu != null) {
                    menu.setBusy(false);
                }

                if (error != null) {
                    failed(player, menu, error);

                    return;
                }

                if (player.isOnline()) {
                    success.accept(result);
                }
            });
        } catch (RuntimeException e) {
            inFlight.remove(id);

            if (menu != null) {
                menu.setBusy(false);
            }

            failed(player, menu, e);
        }
    }

    /**
     * Schedules asynchronous operation completion on the server thread.
     *
     * <p>Both successful and exceptional completions are passed
     * to the supplied callback.</p>
     *
     * <p>Callbacks are skipped after the banking GUI has been closed.
     * Scheduling failures caused by plugin disablement are ignored.</p>
     *
     * @param future   the asynchronous operation
     * @param callback the completion handler receiving the value and error
     * @param <T>      the operation result type
     */
    private <T> void finish(CompletableFuture<T> future, BiConsumer<T, Throwable> callback) {
        future.whenComplete((value, error) -> {
            try {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!closed) {
                        callback.accept(value, error);
                    }
                });
            } catch (IllegalPluginAccessException ignored) {
            }
        });
    }

    /**
     * Handles an unexpected banking GUI operation failure.
     *
     * <p>Logs the underlying exception and reports a configured
     * database error to the player when they remain online.</p>
     *
     * <p>The originating inventory is closed only when it is
     * still the player's current menu.</p>
     *
     * @param player the affected player
     * @param menu   the originating menu, or null when absent
     * @param error  the underlying operation failure
     */
    private void failed(Player player, GuiManager.Menu menu, Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "Bank GUI operation failed", error);
        if (player.isOnline()) {
            messages.send(player, "general.database-error");

            if (menu != null && gui.isCurrent(player, menu)) {
                player.closeInventory();
            }
        }
    }

    /**
     * Discards pending custom transfer selections when a player disconnects.
     *
     * <p>Already submitted database operations are not cancelled
     * by this event.</p>
     *
     * @param event the player quit event
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    /**
     * Shuts down the personal banking GUI.
     *
     * <p>Invalidates future completion callbacks, clears pending
     * selections and local operation tracking, and closes
     * managed inventories.</p>
     *
     * <p>Already submitted database operations are not explicitly
     * cancelled. Database resource cleanup is handled separately
     * during plugin shutdown.</p>
     *
     * <p>Must be called on the Minecraft server thread.</p>
     */
    @Override
    public void close() {
        closed = true;

        pending.clear();
        inFlight.clear();

        gui.close();
    }
}
