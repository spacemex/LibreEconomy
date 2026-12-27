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

@SuppressWarnings("deprecation")
public final class LocalEconomy implements Economy {

    private final LibreEconomy plugin;
    private final EconomyService economy;
    private final CurrencyFormat currency;

    public LocalEconomy(LibreEconomy plugin) {
        this.plugin = Objects.requireNonNull(plugin);
        this.economy = Objects.requireNonNull(plugin.getEconomyService());
        this.currency = CurrencyFormat.fromConfig(plugin.getConfig());
    }

    @Override
    public boolean isEnabled() {
        return plugin.isEnabled() && !plugin.getDatabaseService().isClosed();
    }

    @Override
    public String getName() {
        return plugin.getName();
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return Money.SCALE;
    }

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

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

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

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return false;
    }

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

            var result = deposit ? economy.depositDetailed(playerId, AccountType.WALLET, minor, transactionContext)
                    : economy.withdrawDetailed(playerId, AccountType.WALLET, minor, transactionContext);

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

    private long getBalanceSafely(OfflinePlayer player) {
        try {
            return economy.getBalance(player.getUniqueId());
        } catch (SQLException e) {
            logFailure("getBalanceSafely", player, e);
            return 0L;
        }
    }

    private EconomyResponse success(long amount, long balance) {
        return new EconomyResponse(Money.toDouble(amount), Money.toDouble(balance), EconomyResponse.ResponseType.SUCCESS, null);
    }

    private EconomyResponse failure(long balance, String message) {
        return new EconomyResponse(0.0D, Money.toDouble(balance), EconomyResponse.ResponseType.FAILURE, message);
    }

    private EconomyResponse unsupportedBank() {
        return new EconomyResponse(0.0D, 0.0D, EconomyResponse.ResponseType.NOT_IMPLEMENTED,
                "Named bank accounts are not supported.");
    }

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

    private void logFailure(String operation, OfflinePlayer player, SQLException exception) {
        plugin.getLogger().log(Level.SEVERE, "[Vault] Failed to execute " + operation + " for player " + player.getUniqueId(), exception);
    }
}