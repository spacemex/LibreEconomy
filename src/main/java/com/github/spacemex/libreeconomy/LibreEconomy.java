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

/**
 * Main plugin entry point for LibreEconomy.
 *
 * <p>Coordinates configuration loading, database initialization,
 * service construction, command registration, event listeners,
 * optional integrations, and scheduled interest processing.</p>
 *
 * <p>Core dependencies are initialized in dependency order.
 * Vault and PlaceholderAPI are optional integrations and are
 * not required for native economy functionality.</p>
 *
 * <p>Third-party plugins should obtain economy functionality
 * through the registered native service interfaces rather than
 * directly interacting with internal repositories.</p>
 *
 * @see LibreEconomyAPI
 * @see PaymentAPI
 */
public final class LibreEconomy extends JavaPlugin {

    /**
     * Internal identifier associated with LibreEconomy.
     */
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

    /**
     * Cleanup callback for the optional Vault economy provider.
     *
     * <p>Defaults to a no-operation callback when the integration
     * is unavailable or has not been installed.</p>
     */
    private Runnable vaultCleanup = () -> {};
    /**
     * Cleanup callback for the optional PlaceholderAPI expansion.
     *
     * <p>Defaults to a no-operation callback when the integration
     * is unavailable or has not been installed.</p>
     */
    private Runnable placeholderCleanup = () -> {};

    private Messages messages;

    private BankGui bankGui;

    /**
     * Initializes LibreEconomy and its dependent services.
     *
     * <p>Configuration snapshots and database resources are
     * initialized before constructing economy services.</p>
     *
     * <p>Commands, native API services, optional integrations,
     * player listeners, and interest processing are subsequently
     * initialized in dependency order.</p>
     *
     * <p>Initialization exceptions are logged and cause the plugin
     * to request disablement. Optional GUI and integration failures
     * are handled separately so native functionality can remain active.</p>
     */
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

    /**
     * Shuts down LibreEconomy and releases its resources.
     *
     * <p>Individual component cleanup failures are logged without
     * preventing subsequent ordinary cleanup operations.</p>
     *
     * <p>Database cleanup is attempted even when an earlier
     * shutdown operation fails.</p>
     */
    @Override
    public void onDisable() {
        try {
            if (bankGui != null) {
                try {
                    bankGui.close();
                } catch (RuntimeException | LinkageError e) {
                    getLogger().log(Level.WARNING, "Failed to close banking GUI.", e);
                }
            }

            if (interestService != null) {
                try {
                    interestService.close();
                } catch (RuntimeException | LinkageError e) {
                    getLogger().log(Level.WARNING, "Failed to stop interest service.", e);
                }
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
                getLogger().log(Level.WARNING, "Failed to unregister Vault bridge.", e);
            } finally {
                vaultCleanup = () -> {};
            }

            try {
                getServer().getServicesManager().unregisterAll(this);
            } catch (RuntimeException | LinkageError e) {
                getLogger().log(Level.WARNING, "Failed to unregister native services.", e);
            }
        } finally {
            if (databaseService != null) {
                try {
                    databaseService.close();
                } catch (Exception e) {
                    getLogger().log(Level.SEVERE, "Failed to close database.", e);
                }
            }
        }
    }

    /**
     * Initializes database resources and persistent repositories.
     *
     * <p>Constructs the configured database service and initializes
     * account storage, the transaction ledger, interest scheduling,
     * and payment preference tables.</p>
     *
     * <p>Existing tables and their stored data are preserved by
     * the repository initialization statements.</p>
     *
     * @throws Exception if database or schema initialization fails
     */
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

    /**
     * Constructs the native economy service.
     *
     * <p>Supplies the initialized repositories, configured starting
     * wallet balance, and enabled personal account types.</p>
     */
    private void initializeEconomy() {
        economyService = new EconomyService(playerRepository, transactionRepository, economyConfig.startingBalance(), economyConfig.checkingEnabled(), economyConfig.savingsEnabled());
    }

    /**
     * Constructs the personal banking service using the
     * initialized native economy implementation.
     */
    private void initializeBanking() {
        bankingService = new BankingService(economyService);
    }

    /**
     * Registers the player account initialization listener.
     *
     * <p>Also submits asynchronous account initialization attempts
     * for players who are already connected to the server.</p>
     */
    private void initializeListeners() {
        var listener = new PlayerConnectionListener(economyService, getLogger());

        getServer().getPluginManager().registerEvents(listener, this);

        for (var player : getServer().getOnlinePlayers()) {
            listener.initializeAccount(player.getUniqueId());
        }
    }

    /**
     * Initializes the optional Vault economy integration.
     *
     * <p>Registration is attempted only when the integration is
     * enabled by configuration and Vault is available.</p>
     *
     * <p>The integration preserves an existing economy provider
     * rather than replacing it.</p>
     *
     * <p>Integration initialization failures are logged without
     * disabling native economy functionality.</p>
     */
    private void initializeVault() {
        if (!integrationConfig.vaultEnabled()) {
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

    /**
     * Initializes configurable messages and command handlers.
     *
     * <p>Attempts to initialize the personal banking GUI before
     * registering command executors.</p>
     *
     * <p>If GUI initialization fails, text-based banking commands
     * remain available.</p>
     *
     * <p>Command handlers share a common command context containing
     * economy services, messages, and command utilities.</p>
     *
     * @throws IOException if message resource initialization fails
     */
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

    /**
     * Registers LibreEconomy's native API services.
     *
     * <p>The economy and payment interfaces are registered through
     * Bukkit's ServicesManager using normal service priority.</p>
     *
     * <p>Third-party plugins may retrieve these interfaces without
     * depending on the optional Vault integration.</p>
     *
     * @see LibreEconomyAPI
     * @see PaymentAPI
     */
    private void initializeAPI() {
        getServer().getServicesManager().register(LibreEconomyAPI.class, economyService, this, ServicePriority.Normal);
        getServer().getServicesManager().register(PaymentAPI.class, paymentService, this, ServicePriority.Normal);

        getLogger().info("Native Payment API registered.");
        getLogger().info("Native LibreEconomy API registered.");
    }

    /**
     * Initializes and starts the savings interest service.
     *
     * <p>The service determines whether periodic processing should
     * begin according to the configured savings policy.</p>
     */
    private void initializeInterest() {
        interestService = new InterestService(this, playerRepository, economyConfig.savingsPolicy());

        interestService.start();
    }

    /**
     * Constructs the voluntary player payment service.
     *
     * <p>Uses the configured payment policy to determine account
     * selection, payment restrictions, and preference availability.</p>
     *
     * <p>Logs a configuration warning when payments require checking
     * accounts but checking accounts are disabled.</p>
     */
    private void initializePayments() {
        var policy = economyConfig.paymentPolicy();

        paymentService = new PaymentService(getServer(), playerRepository, policy);

        if (policy.requireChecking() && !policy.isAccountEnabled(AccountType.CHECKING)) {
            getLogger().warning("Player payments require checking accounts, " + "but checking accounts are disabled.");
        }
    }

    /**
     * Initializes the optional PlaceholderAPI integration.
     *
     * <p>Registration is attempted only when the integration is
     * enabled by configuration and PlaceholderAPI is available.</p>
     *
     * <p>The expansion provides display-oriented economy values
     * using asynchronously refreshed player snapshots.</p>
     *
     * <p>Integration initialization failures are logged without
     * disabling native economy functionality.</p>
     */
    private void initializePlaceholderAPI() {
        if (!integrationConfig.placeholder().enabled()) {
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
     * Loads immutable configuration snapshots from config.yml.
     *
     * <p>Economy rules, database settings, and optional integration
     * settings are loaded before constructing dependent services.</p>
     *
     * <p>Configuration snapshots represent startup settings and
     * are not automatically refreshed after initialization.</p>
     *
     * @throws IllegalArgumentException if required settings are invalid
     */
    private void initializeConfiguration() {
        var config = getConfig();

        economyConfig = EconomyConfig.load(config);
        storageConfig = StorageConfig.load(config);
        integrationConfig = IntegrationConfig.load(config);
    }

    /**
     * Registers a command executor and its tab completion handler.
     *
     * <p>The command must already be declared in plugin.yml.</p>
     *
     * @param name     the registered command name
     * @param executor the command executor and tab completion handler
     * @throws NullPointerException if the command is not declared
     */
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

    /**
     * Returns the native LibreEconomy API.
     *
     * <p>Third-party plugins should preferably obtain this service
     * through Bukkit's ServicesManager.</p>
     *
     * @return the initialized native economy API
     */
    public LibreEconomyAPI getAPI() {
        return economyService;
    }

    public InterestService getInterestService() {
        return interestService;
    }

    /**
     * Returns the personal banking GUI when available.
     *
     * @return the initialized banking GUI, or null if unavailable
     */
    public BankGui getBankGui() {
        return bankGui;
    }

    /**
     * Returns the economy configuration snapshot loaded during startup.
     *
     * @return the immutable economy configuration
     */
    public EconomyConfig getEconomyConfig() {
        return economyConfig;
    }

    /**
     * Returns the optional integration configuration snapshot.
     *
     * @return the immutable integration configuration
     */
    public IntegrationConfig getIntegrationConfig() {
        return integrationConfig;
    }

    public PaymentService getPaymentService() {
        return paymentService;
    }

    /**
     * Returns the native player payment API.
     *
     * <p>Provides policy-aware voluntary payments and
     * personal payment preference management.</p>
     *
     * @return the initialized native payment API
     */
    public PaymentAPI getPaymentAPI() {
        return paymentService;
    }

    public Messages getMessages() {
        return messages;
    }
}