package com.github.spacemex.libreeconomy.integration.vault;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import com.github.spacemex.libreeconomy.api.TransactionContext;
import com.github.spacemex.libreeconomy.service.EconomyService;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Money;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.OfflinePlayer;

import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

/**
 * Adapts LibreEconomy's native economy implementation to the
 * Vault economy interface.
 *
 * <p>Vault monetary operations exclusively target player wallets.
 * Personal checking and savings accounts remain available
 * through LibreEconomy's native economy API.</p>
 *
 * <p>Account balances are global rather than world-specific.
 * Named Vault bank accounts are not supported.</p>
 *
 * <p>Vault represents monetary amounts as floating-point values
 * in major currency units. This adapter converts those values
 * into LibreEconomy's integer-based minor currency units.</p>
 *
 * <p>Database operations are synchronous and may block the
 * calling thread.</p>
 *
 * <p>Player payment preferences do not restrict ordinary
 * Vault deposits and withdrawals.</p>
 *
 * @see EconomyService
 * @see Money
 * @see VaultIntegration
 */
@SuppressWarnings("deprecation")
public final class LocalEconomy implements Economy {

    private final LibreEconomy plugin;
    private final EconomyService economy;
    private final CurrencyFormat currency;

    /**
     * Constructs the Vault-compatible economy provider.
     *
     * @param plugin the initialized LibreEconomy plugin
     * @throws NullPointerException if the plugin or economy service is null
     */
    public LocalEconomy(LibreEconomy plugin) {
        this.plugin = Objects.requireNonNull(plugin);
        this.economy = Objects.requireNonNull(plugin.getEconomyService());
        this.currency = plugin.getEconomyConfig().currency();
    }

    /**
     * Determines whether the underlying economy is available.
     *
     * @return true if LibreEconomy is enabled and its database
     *         connection pool remains open
     */
    @Override
    public boolean isEnabled() {
        return plugin.isEnabled() && !plugin.getDatabaseService().isClosed();
    }

    @Override
    public String getName() {
        return plugin.getName();
    }

    /**
     * Determines whether named Vault bank accounts are supported.
     *
     * <p>LibreEconomy's personal checking and savings accounts are
     * separate from Vault's named bank account abstraction.</p>
     *
     * @return false because named Vault banks are not implemented
     */
    @Override
    public boolean hasBankSupport() {
        return false;
    }

    /**
     * Returns the supported monetary decimal precision.
     *
     * @return the fixed currency scale defined by {@link Money#SCALE}
     */
    @Override
    public int fractionalDigits() {
        return Money.SCALE;
    }

    /**
     * Formats a Vault monetary amount using LibreEconomy's currency settings.
     *
     * <p>The supplied amount is converted to minor currency units
     * before applying the configured currency format.</p>
     *
     * @param amount the amount in major currency units
     * @return the formatted currency amount, or an invalid amount
     *         message if conversion fails
     */
    @Override
    public String format(double amount) {
        try {
            return currency.format(Money.toMinor(amount));
        } catch (IllegalArgumentException | ArithmeticException e) {
            return "Invalid amount";
        }
    }

    @Override
    public String currencyNamePlural() {
        return currency.plural();
    }

    @Override
    public String currencyNameSingular() {
        return currency.singular();
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        if (!isEnabled() || player == null) {
            return false;
        }

        try {
            return economy.hasAccount(player.getUniqueId());
        } catch (SQLException e) {
            logFailure("hasAccount", player, e);

            return false;
        }
    }

    @Override
    public boolean hasAccount(String playerName) {
        return hasAccount(resolvePlayer(playerName));
    }

    /**
     * Determines whether the player has an existing economy account.
     *
     * <p>Returns false when the economy is unavailable, the player
     * is invalid, or the database operation fails.</p>
     *
     * @param player the player whose account is being checked
     * @return true if the economy account exists
     */
    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    /**
     * Creates a player economy account using the configured starting balance.
     *
     * <p>Existing accounts are not reset or otherwise modified.</p>
     *
     * @param player the player whose account should be created
     * @return true if a new account was successfully created
     */
    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        if (!isEnabled() || player == null) {
            return false;
        }

        try {
            return economy.createAccount(player.getUniqueId());
        } catch (SQLException e) {
            logFailure("createPlayerAccount", player, e);

            return false;
        }
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        return createPlayerAccount(resolvePlayer(playerName));
    }

    /**
     * World-specific account creation is not supported.
     *
     * <p>LibreEconomy maintains a single global economy account
     * for each player.</p>
     *
     * @return false
     */
    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return false;
    }

    /**
     * World-specific account creation is not supported.
     *
     * <p>LibreEconomy maintains a single global economy account
     * for each player.</p>
     *
     * @return false
     */
    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return false;
    }


    @Override
    public double getBalance(OfflinePlayer player) {
        if (!isEnabled() || player == null) {
            return 0.0D;
        }

        try {
            return Money.toDouble(economy.getBalance(player.getUniqueId()));
        } catch (SQLException e) {
            logFailure("getBalance", player, e);

            throw new IllegalStateException("Unable to retrieve economy balance", e);
        }
    }

    @Override
    public double getBalance(String playerName) {
        return getBalance(resolvePlayer(playerName));
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    /**
     * Determines whether the player's wallet contains sufficient funds.
     *
     * <p>The supplied amount must be finite, non-negative, and
     * representable at the supported monetary precision after rounding.</p>
     *
     * <p>Checking overdraft capacity and savings balances are not
     * considered available wallet funds.</p>
     *
     * @param player the account owner
     * @param amount the requested amount in major currency units
     * @return true if sufficient wallet funds are available
     */
    @Override
    public boolean has(OfflinePlayer player, double amount) {
        if (!isEnabled() || player == null) {
            return false;
        }

        try {
            long minor = validateAmount(amount);

            return economy.has(player.getUniqueId(), AccountType.WALLET, minor);
        } catch (IllegalArgumentException | ArithmeticException e) {
            return false;
        } catch (SQLException e) {
            logFailure("has", player, e);

            return false;
        }
    }

    @Override
    public boolean has(String playerName, double amount) {
        return has(resolvePlayer(playerName), amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    /**
     * Deposits funds into the player's global wallet.
     *
     * <p>Eligible deposits may trigger automatic checking debt
     * recovery. The response balance reflects applicable recovery,
     * while the response amount represents the gross deposit.</p>
     *
     * @param player the account owner
     * @param amount the deposit amount in major currency units
     * @return the Vault economy response
     */
    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return mutate(player, amount, true);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return depositPlayer(resolvePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    /**
     * Withdraws funds from the player's global wallet.
     *
     * <p>Wallet withdrawals do not borrow funds from checking
     * accounts or withdraw from savings accounts.</p>
     *
     * @param player the account owner
     * @param amount the withdrawal amount in major currency units
     * @return the Vault economy response
     */
    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return mutate(player, amount, false);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdrawPlayer(resolvePlayer(playerName), amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return unsupportedBank();
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return unsupportedBank();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }

    /**
     * Executes a Vault-compatible wallet mutation.
     *
     * <p>Validates economy availability, player identity, and
     * the supplied monetary amount before invoking the native
     * economy implementation.</p>
     *
     * <p>A zero amount is treated as a successful no-operation
     * when the player has an existing economy account.</p>
     *
     * <p>Positive monetary operations use detailed economy results
     * to obtain the associated account balance without requiring
     * a separate post-transaction balance query.</p>
     *
     * <p>Successful mutations use Vault-origin transaction metadata.</p>
     *
     * <p>Business-rule failures, invalid amounts, and SQL failures
     * are converted into unsuccessful Vault economy responses.</p>
     *
     * @param player  the account owner
     * @param amount  the amount in major currency units
     * @param deposit true for a deposit, false for a withdrawal
     * @return the corresponding Vault economy response
     */
    private EconomyResponse mutate(OfflinePlayer player, double amount, boolean deposit) {
        if (!isEnabled()) {
            return failure(0L, "Economy is not enabled.");
        }

        if (player == null) {
            return failure(0L, "Invalid player.");
        }

        try {
            long minor = validateAmount(amount);
            var playerId = player.getUniqueId();

            if (minor == 0L) {
                var account = economy.findAccount(playerId);

                if (account.isEmpty()) {
                    return failure(0L, "Account does not exist.");
                }

                return success(0L, account.get().balance());
            }

            var transactionContext = TransactionContext.vault();

            var result = deposit ? economy.depositDetailed(playerId, AccountType.WALLET, minor, transactionContext) : economy.withdrawDetailed(playerId, AccountType.WALLET, minor, transactionContext);

            if (!result.isSuccess()) {
                return failure(result.balance(), getErrorMessage(result.result()));
            }

            return success(minor, result.balance());
        } catch (IllegalArgumentException | ArithmeticException e) {
            return failure(getBalanceSafely(player), "Invalid monetary amount.");
        } catch (SQLException e) {
            logFailure(deposit ? "depositPlayer" : "withdrawPlayer", player, e);

            return failure(0L, "Database operation failed.");
        }
    }

    /**
     * Validates and converts a Vault monetary amount into minor units.
     *
     * <p>Rejects negative values, non-finite values, and positive
     * amounts that round to zero at the supported currency scale.</p>
     *
     * <p>Conversion uses the rounding behavior defined by
     * {@link Money#toMinor(double)}.</p>
     *
     * @param amount the amount in major currency units
     * @return the validated amount in minor currency units
     * @throws IllegalArgumentException if the amount is invalid
     * @throws ArithmeticException if conversion exceeds monetary limits
     */
    private long validateAmount(double amount) {
        if (!Double.isFinite(amount) || amount < 0) {
            throw new IllegalArgumentException("Amount must be finite and nonnegative.");
        }

        long minor = Money.toMinor(amount);

        if (amount > 0 && minor == 0L) {
            throw new IllegalArgumentException("Amount is below monetary precision.");
        }

        return minor;
    }

    /**
     * Attempts to retrieve the player's stored wallet balance
     * for an unsuccessful economy response.
     *
     * <p>Database failures are logged and represented by a zero
     * fallback balance. This fallback must not be interpreted
     * as a verified account balance.</p>
     *
     * @param player the account owner
     * @return the wallet balance in minor currency units,
     *         or zero if retrieval fails
     */
    private long getBalanceSafely(OfflinePlayer player) {
        try {
            return economy.getBalance(player.getUniqueId());
        } catch (SQLException e) {
            logFailure("getBalanceSafely", player, e);

            return 0L;
        }
    }

    /**
     * Constructs a successful Vault economy response.
     *
     * <p>Converts the operation amount and associated balance
     * from minor currency units into Vault's floating-point
     * major currency representation.</p>
     *
     * @param amount  the processed amount in minor currency units
     * @param balance the associated wallet balance in minor currency units
     * @return the successful economy response
     */
    private EconomyResponse success(long amount, long balance) {
        return new EconomyResponse(Money.toDouble(amount), Money.toDouble(balance), EconomyResponse.ResponseType.SUCCESS, null);
    }

    /**
     * Constructs an unsuccessful Vault economy response.
     *
     * <p>The processed amount is reported as zero.</p>
     *
     * @param balance the associated balance in minor currency units
     * @param message the failure description
     * @return the unsuccessful economy response
     */
    private EconomyResponse failure(long balance, String message) {
        return new EconomyResponse(0.0D, Money.toDouble(balance), EconomyResponse.ResponseType.FAILURE, message);
    }

    /**
     * Constructs a response indicating that named Vault bank
     * operations are not implemented.
     *
     * @return a response with the NOT_IMPLEMENTED response type
     */
    private EconomyResponse unsupportedBank() {
        return new EconomyResponse(0.0D, 0.0D, EconomyResponse.ResponseType.NOT_IMPLEMENTED,
                "Named bank accounts are not supported.");
    }

    /**
     * Converts a native economy result into a Vault-compatible
     * human-readable error description.
     *
     * @param result the native economy operation result
     * @return the corresponding error description
     */
    private String getErrorMessage(EconomyResult result) {
        return switch (result) {
            case SUCCESS -> "";
            case ACCOUNT_NOT_FOUND -> "Account does not exist.";
            case ACCOUNT_DISABLED -> "Account is disabled.";
            case INVALID_AMOUNT -> "Invalid monetary amount.";
            case INSUFFICIENT_FUNDS -> "Insufficient funds.";
            case BALANCE_LIMIT -> "Maximum balance exceeded.";
            case SAME_ACCOUNT -> "Cannot transfer to the same account.";
            case CONFLICT -> "Concurrent balance modification.";
            case OVERDRAFT_LIMIT -> "Maximum overdraft limit exceeded.";
            case INSUFFICIENT_DEBT -> "Insufficient outstanding debt.";
            case PAYMENTS_DISABLED -> "Player payments are disabled.";
            case PAYMENT_REJECTED -> "The recipient cannot accept this payment.";
            case PAYMENT_BELOW_MINIMUM -> "Payment is below the minimum amount.";
            case PAYMENT_ABOVE_MAXIMUM -> "Payment exceeds the maximum amount.";
            case OFFLINE_PAYMENT_DISABLED -> "The recipient must be online.";
            case PREFERENCE_DISABLED -> "This payment preference is disabled.";
        };
    }

    /**
     * Resolves a player for legacy name-based Vault operations.
     *
     * <p>Attempts an exact online player lookup before falling
     * back to Bukkit's offline player lookup.</p>
     *
     * <p>Unlike command target resolution, this method does not
     * restrict lookups to previously known offline player names.</p>
     *
     * @param playerName the supplied player name
     * @return the resolved player, or null if the name is null or blank
     */
    private OfflinePlayer resolvePlayer(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return null;
        }

        var online = plugin.getServer().getPlayerExact(playerName);

        if (online != null) {
            return online;
        }

        return plugin.getServer().getOfflinePlayer(playerName);
    }

    /**
     * Logs a database failure encountered during a Vault operation.
     *
     * @param operation the attempted Vault operation
     * @param player    the affected player
     * @param exception the underlying database failure
     */
    private void logFailure(String operation, OfflinePlayer player, SQLException exception) {
        plugin.getLogger().log(Level.SEVERE, "[Vault] Failed to execute " + operation + " for player " + player.getUniqueId(), exception);
    }
}