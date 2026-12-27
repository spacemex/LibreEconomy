package com.github.spacemex.libreeconomy;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import com.github.spacemex.libreeconomy.command.*;
import com.github.spacemex.libreeconomy.database.DatabaseService;
import com.github.spacemex.libreeconomy.gui.BankGui;
import com.github.spacemex.libreeconomy.integration.placeholderapi.PlaceholderIntegration;
import com.github.spacemex.libreeconomy.integration.vault.VaultIntegration;
import com.github.spacemex.libreeconomy.listener.PlayerConnectionListener;
import com.github.spacemex.libreeconomy.model.CheckingPolicy;
import com.github.spacemex.libreeconomy.model.PaymentPolicy;
import com.github.spacemex.libreeconomy.model.SavingsPolicy;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import com.github.spacemex.libreeconomy.repository.TransactionRepository;
import com.github.spacemex.libreeconomy.service.BankingService;
import com.github.spacemex.libreeconomy.service.EconomyService;
import com.github.spacemex.libreeconomy.service.InterestService;
import com.github.spacemex.libreeconomy.service.PaymentService;
import com.github.spacemex.libreeconomy.util.Messages;
import com.github.spacemex.libreeconomy.util.Money;
import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.logging.Level;

public final class LibreEconomy extends JavaPlugin {

    public static final String PLUGIN_ID = "libre_economy";

    private PlayerRepository playerRepository;
    private TransactionRepository transactionRepository;

    private DatabaseService databaseService;
    private EconomyService economyService;
    private BankingService bankingService;
    private InterestService interestService;
    private PaymentService paymentService;

    private Runnable vaultCleanup = () -> {
    };
    private Runnable placeholderCleanup = () -> {
    };

    private Messages messages;

    private BankGui bankGui;

    private long startingBalance;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        try {
            initializeDatabase();
            initializeEconomy();
            initializeBanking();
            initializePayments();
            initializeCommands();
            initializeAPI();
            initializeVault();
            initializePlaceholderAPI();
            initializeListeners();
            initializeInterest();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Failed to initialize LibreEconomy", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("LibreEconomy enabled successfully.");
    }

    @Override
    public void onDisable() {
        if (bankGui != null) {
            bankGui.close();
        }

        if (interestService != null) {
            interestService.close();
        }

        try {

            placeholderCleanup.run();

        } catch (RuntimeException | LinkageError e) {

            getLogger().log(
                    Level.WARNING,
                    "Failed to unregister PlaceholderAPI expansion.",
                    e
            );

        } finally {

            placeholderCleanup = () -> {
            };
        }

        try {
            vaultCleanup.run();
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "Failed to unregister Vault bridge", e);
        } finally {
            vaultCleanup = () -> {
            };
            getServer().getServicesManager().unregisterAll(this);

            if (databaseService != null) {
                try {
                    databaseService.close();
                } catch (Exception e) {
                    getLogger().log(Level.SEVERE, "Failed to close database", e);
                }
            }
        }
    }

    private void initializeDatabase() throws Exception {
        CheckingPolicy checkingPolicy = loadCheckingPolicy();

        databaseService = new DatabaseService(this);

        transactionRepository = new TransactionRepository(databaseService);
        playerRepository = new PlayerRepository(databaseService, transactionRepository, checkingPolicy);

        playerRepository.initialize();
        transactionRepository.initialize();
        playerRepository.initializeInterest();
        playerRepository.initializePayments();

        getLogger().info("Database initialized: " + databaseService.getType());
    }

    private void initializeEconomy() {
        var config = getConfig();

        startingBalance = Money.toMinor(config.getString("Economy.Settings.first-join-balance", "500.00"));

        economyService = new EconomyService(playerRepository, transactionRepository, startingBalance,
                config.getBoolean("Economy.Settings.checking", true),
                config.getBoolean("Economy.Settings.savings", true));
    }

    private void initializeBanking() {
        bankingService = new BankingService(economyService);
    }

    private void initializeListeners() {
        var listener = new PlayerConnectionListener(economyService, getLogger());

        getServer().getPluginManager().registerEvents(listener, this);

        for (var player : getServer().getOnlinePlayers()) {
            listener.initializeAccount(player.getUniqueId());
        }
    }

    private void initializeVault() {
        if (!getConfig().getBoolean("Integrations.Vault.enabled", true)) {
            getLogger().info("Vault integration disabled.");
            return;
        }

        if (!getServer().getPluginManager().isPluginEnabled("Vault")) {
            getLogger().info("Vault not installed. Running in standalone mode.");
            return;
        }

        try {
            vaultCleanup = VaultIntegration.install(this);
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "Vault integration unavailable. " + "Native economy remains active.", e);
        }
    }

    private void initializeCommands() throws IOException {
        messages = new Messages(this);

        try {
            bankGui = new BankGui(this, messages);
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.WARNING,
                    "Banking GUI unavailable; text commands remain active.", e);
        }

        CommandContext context = new CommandContext(this, messages);

        registerCommand("balance", new BalanceCommand(context));
        registerCommand("pay", new PayCommand(context, paymentService));
        registerCommand("eco", new EconomyCommand(context));
        registerCommand("bank", new BankCommand(context, bankingService));
    }

    private void initializeAPI() {
        getServer().getServicesManager().register(LibreEconomyAPI.class, economyService, this, ServicePriority.Normal);
        getServer().getServicesManager().register(
                PaymentAPI.class,
                paymentService,
                this,
                ServicePriority.Normal
        );

        getLogger().info("Native Payment API registered.");
        getLogger().info("Native LibreEconomy API registered.");
    }

    private void initializeInterest() {
        SavingsPolicy policy = loadSavingsPolicy();
        interestService = new InterestService(this, playerRepository, policy);
        interestService.start();
    }

    private void initializePayments() {

        PaymentPolicy policy = loadPaymentPolicy();

        paymentService = new PaymentService(
                getServer(),
                economyService,
                playerRepository,
                policy
        );

        if (policy.requireChecking()
                && !economyService.isAccountEnabled(
                policy.sourceAccount()
        )) {

            getLogger().warning(
                    "Player payments require checking accounts, "
                            + "but checking accounts are disabled."
            );
        }
    }

    private void initializePlaceholderAPI() {

        if (!getConfig().getBoolean(
                "Integrations.PlaceholderAPI.enabled",
                true
        )) {

            getLogger().info(
                    "PlaceholderAPI integration disabled."
            );

            return;
        }

        if (!getServer().getPluginManager()
                .isPluginEnabled("PlaceholderAPI")) {

            getLogger().info(
                    "PlaceholderAPI not installed. Skipping integration."
            );

            return;
        }

        try {

            placeholderCleanup =
                    PlaceholderIntegration.install(this);

        } catch (RuntimeException | LinkageError e) {

            getLogger().log(
                    Level.WARNING,
                    "PlaceholderAPI integration unavailable.",
                    e
            );
        }
    }

    public PaymentService getPaymentService() {
        return paymentService;
    }

    public PaymentAPI getPaymentAPI() {
        return paymentService;
    }

    private SavingsPolicy loadSavingsPolicy() {
        var config = getConfig();

        String path = "Economy.Banking.Savings.";

        long ticks = config.getLong(path + "timer", 72000L);

        if (ticks <= 0L) {
            throw new IllegalArgumentException("Savings interest timer must be positive.");
        }

        long intervalSeconds = 1L + (ticks - 1L) / 20L;

        return new SavingsPolicy(
                config.getBoolean("Economy.Settings.savings", true)
                        && config.getBoolean(path + "allow-interest", true),
                config.getBoolean(path + "require-permission", true),
                config.getBoolean(path + "enforce-online-only", false),
                new BigDecimal(config.getString(path + "rate", "0.3")),
                intervalSeconds,
                Money.toMinor(config.getString(path + "minimum-balance", "100.00")),
                readOptionalMoneyLimit(path + "maximum-eligible-balance", "100000.00"),
                readOptionalMoneyLimit(path + "maximum-interest-payment", "500.00"),
                config.getBoolean(path + "apply-interest-to-debt", true),
                config.getBoolean(path + "disallow-with-debt", true));
    }

    private PaymentPolicy loadPaymentPolicy() {

        var config = getConfig();

        String path = "Economy.Payments.";

        var enabledAccounts = EnumSet.noneOf(AccountType.class);

        for (AccountType type : AccountType.values()) {

            if (economyService.isAccountEnabled(type)) {
                enabledAccounts.add(type);
            }
        }

        return new PaymentPolicy(

                config.getBoolean(
                        path + "enabled",
                        true
                ),

                config.getBoolean(
                        path + "require-checking",
                        false
                ),

                Money.toMinor(
                        config.getString(
                                path + "min-pay-amount",
                                "0.01"
                        )
                ),

                readOptionalMoneyLimit(
                        path + "max-pay-amount",
                        "-1"
                ),

                config.getBoolean(
                        path + "allow-offline-payments",
                        true
                ),

                config.getBoolean(
                        path + "allow-overdraft-payments",
                        true
                ),

                config.getBoolean(
                        path + "honor-ignored-list",
                        true
                ),

                config.getBoolean(
                        path + "allow-player-toggle",
                        true
                ),

                config.getBoolean(
                        path + "default-accept-payments", true),

                config.getBoolean(
                        path + "allow-player-account-selection",
                        true
                ),

                AccountType.valueOf(
                        config.getString(
                                path + "default-payment-account",
                                "WALLET"
                        ).trim().toUpperCase(Locale.ROOT)
                ),

                enabledAccounts
        );
    }

    private void registerCommand(String name, TabExecutor executor) {
        var command = Objects.requireNonNull(getCommand(name), "Command not defined in plugin.yml: " + name);

        command.setExecutor(executor);
        command.setTabCompleter(executor);
    }

    private long readOptionalMoneyLimit(String path, String defaultValue) {
        BigDecimal value = new BigDecimal(getConfig().getString(path, defaultValue));

        if (value.compareTo(BigDecimal.valueOf(-1)) == 0) {
            return -1L;
        }

        if (value.signum() < 0) {
            throw new IllegalArgumentException("Invalid monetary limit: " + path);
        }

        return Money.toMinor(value);
    }

    public Messages getMessages() {
        return messages;
    }

    private CheckingPolicy loadCheckingPolicy() {
        var config = getConfig();

        String path = "Economy.Banking.Checking.";

        boolean enabled = config.getBoolean("Economy.Settings.checking", true);

        return new CheckingPolicy(
                enabled && config.getBoolean(path + "allow-overdraft", true),
                Money.toMinor(config.getString(path + "max-overdraft", "10000.00")),
                Money.toMinor(config.getString(path + "overdraft-fee", "100.00")),
                enabled && config.getBoolean(path + "attempt-auto-collect", true));
    }

    public DatabaseService getDatabaseService() {
        return databaseService;
    }

    public PlayerRepository getPlayerRepository() {
        return playerRepository;
    }

    public EconomyService getEconomyService() {
        return economyService;
    }

    public TransactionRepository getTransactionRepository() {
        return transactionRepository;
    }

    public long getStartingBalance() {
        return startingBalance;
    }

    public BankingService getBankingService() {
        return bankingService;
    }

    public LibreEconomyAPI getAPI() {
        return economyService;
    }

    public InterestService getInterestService() {
        return interestService;
    }

    public BankGui getBankGui() {
        return bankGui;
    }
}