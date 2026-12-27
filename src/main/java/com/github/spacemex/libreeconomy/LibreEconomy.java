package com.github.spacemex.libreeconomy;

import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.LibreEconomyAPI;
import com.github.spacemex.libreeconomy.api.PaymentAPI;
import com.github.spacemex.libreeconomy.command.*;
import com.github.spacemex.libreeconomy.config.EconomyConfig;
import com.github.spacemex.libreeconomy.config.IntegrationConfig;
import com.github.spacemex.libreeconomy.config.StorageConfig;
import com.github.spacemex.libreeconomy.database.DatabaseService;
import com.github.spacemex.libreeconomy.gui.BankGui;
import com.github.spacemex.libreeconomy.integration.placeholderapi.PlaceholderIntegration;
import com.github.spacemex.libreeconomy.integration.vault.VaultIntegration;
import com.github.spacemex.libreeconomy.listener.PlayerConnectionListener;
import com.github.spacemex.libreeconomy.repository.PlayerRepository;
import com.github.spacemex.libreeconomy.repository.TransactionRepository;
import com.github.spacemex.libreeconomy.service.BankingService;
import com.github.spacemex.libreeconomy.service.EconomyService;
import com.github.spacemex.libreeconomy.service.InterestService;
import com.github.spacemex.libreeconomy.service.PaymentService;
import com.github.spacemex.libreeconomy.util.Messages;
import org.bukkit.command.TabExecutor;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.Objects;
import java.util.logging.Level;

public final class LibreEconomy extends JavaPlugin {

    public static final String PLUGIN_ID = "libre_economy";

    private EconomyConfig economyConfig;
    private StorageConfig storageConfig;
    private IntegrationConfig integrationConfig;

    private PlayerRepository playerRepository;
    private TransactionRepository transactionRepository;

    private DatabaseService databaseService;
    private EconomyService economyService;
    private BankingService bankingService;
    private InterestService interestService;
    private PaymentService paymentService;

    private Runnable vaultCleanup = () -> {};
    private Runnable placeholderCleanup = () -> {};

    private Messages messages;

    private BankGui bankGui;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        try {
            initializeConfiguration();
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
            getLogger().log(Level.WARNING, "Failed to unregister PlaceholderAPI expansion.", e);
        } finally {
            placeholderCleanup = () -> {};
        }

        try {
            vaultCleanup.run();
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "Failed to unregister Vault bridge", e);
        } finally {
            vaultCleanup = () -> {};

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
        databaseService = new DatabaseService(getDataFolder(), storageConfig);
        transactionRepository = new TransactionRepository(databaseService);
        playerRepository = new PlayerRepository(databaseService, transactionRepository, economyConfig.checkingPolicy());

        playerRepository.initialize();
        transactionRepository.initialize();
        playerRepository.initializeInterest();
        playerRepository.initializePayments();

        getLogger().info("Database initialized: " + databaseService.getType());
    }

    private void initializeEconomy() {
        economyService = new EconomyService(playerRepository, transactionRepository, economyConfig.startingBalance(), economyConfig.checkingEnabled(), economyConfig.savingsEnabled());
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
        if (!integrationConfig.placeholder().enabled()) {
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
            getLogger().log(Level.WARNING, "Banking GUI unavailable; text commands remain active.", e);
        }

        CommandContext context = new CommandContext(this, messages);

        registerCommand("balance", new BalanceCommand(context));
        registerCommand("pay", new PayCommand(context, paymentService));
        registerCommand("eco", new EconomyCommand(context));
        registerCommand("bank", new BankCommand(context, bankingService));
    }

    private void initializeAPI() {
        getServer().getServicesManager().register(LibreEconomyAPI.class, economyService, this, ServicePriority.Normal);
        getServer().getServicesManager().register(PaymentAPI.class, paymentService, this, ServicePriority.Normal);

        getLogger().info("Native Payment API registered.");
        getLogger().info("Native LibreEconomy API registered.");
    }

    private void initializeInterest() {
        interestService = new InterestService(this, playerRepository, economyConfig.savingsPolicy());

        interestService.start();
    }

    private void initializePayments() {
        var policy = economyConfig.paymentPolicy();

        paymentService = new PaymentService(getServer(), playerRepository, policy);

        if (policy.requireChecking() && !policy.isAccountEnabled(AccountType.CHECKING)) {
            getLogger().warning("Player payments require checking accounts, " + "but checking accounts are disabled.");
        }
    }

    private void initializePlaceholderAPI() {
        if (!getConfig().getBoolean("Integrations.PlaceholderAPI.enabled", true)) {
            getLogger().info("PlaceholderAPI integration disabled.");

            return;
        }

        if (!getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            getLogger().info("PlaceholderAPI not installed. Skipping integration.");

            return;
        }

        try {
            placeholderCleanup = PlaceholderIntegration.install(this);
        } catch (RuntimeException | LinkageError e) {
            getLogger().log(Level.WARNING, "PlaceholderAPI integration unavailable.", e);
        }
    }

    /**
     * Loads immutable configuration snapshots before
     * initializing the plugin's services.
     */
    private void initializeConfiguration() {
        var config = getConfig();

        economyConfig = EconomyConfig.load(config);
        storageConfig = StorageConfig.load(config);
        integrationConfig = IntegrationConfig.load(config);
    }

    private void registerCommand(String name, TabExecutor executor) {
        var command = Objects.requireNonNull(getCommand(name), "Command not defined in plugin.yml: " + name);

        command.setExecutor(executor);
        command.setTabCompleter(executor);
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

    public EconomyConfig getEconomyConfig() {
        return economyConfig;
    }

    public IntegrationConfig getIntegrationConfig() {
        return integrationConfig;
    }

    public PaymentService getPaymentService() {
        return paymentService;
    }

    public PaymentAPI getPaymentAPI() {
        return paymentService;
    }

    public Messages getMessages() {
        return messages;
    }
}