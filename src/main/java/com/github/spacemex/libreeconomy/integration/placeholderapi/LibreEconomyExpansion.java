package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.AccountType;
import com.github.spacemex.libreeconomy.model.PaymentPolicy;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Money;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * Internal PlaceholderAPI expansion for LibreEconomy.
 * <p>
 * All monetary values are obtained from asynchronously
 * refreshed snapshots rather than synchronous SQL queries.
 */
public final class LibreEconomyExpansion extends PlaceholderExpansion {

    private static final Set<String> PLAYER_PLACEHOLDERS =
            Set.of(
                    "balance",
                    "balance_formatted",
                    "wallet",
                    "wallet_formatted",
                    "checking",
                    "checking_formatted",
                    "savings",
                    "savings_formatted",
                    "debt",
                    "has_debt",
                    "net_worth",
                    "payment_account",
                    "accepts_payments",
                    "ignored_count"
            );

    private final PlaceholderSnapshotCache cache;
    private final CurrencyFormat currency;
    private final PaymentPolicy paymentPolicy;

    private final String version;
    private final String unavailable;

    private final boolean checkingEnabled;
    private final boolean savingsEnabled;

    public LibreEconomyExpansion(LibreEconomy plugin) {

        var config = plugin.getConfig();

        String path = "Integrations.PlaceholderAPI.";

        this.currency = CurrencyFormat.fromConfig(config);

        this.paymentPolicy = plugin
                .getPaymentService()
                .getPolicy();

        this.version = plugin.getDescription().getVersion();

        this.unavailable = config.getString(
                path + "unavailable-value",
                "N/A"
        );

        this.checkingEnabled = plugin.getAPI()
                .isAccountEnabled(AccountType.CHECKING);

        this.savingsEnabled = plugin.getAPI()
                .isAccountEnabled(AccountType.SAVINGS);

        this.cache = new PlaceholderSnapshotCache(

                plugin.getAPI(),
                plugin.getPaymentAPI(),
                plugin.getLogger(),

                config.getInt(
                        path + "refresh-seconds",
                        5
                ),

                config.getInt(
                        path + "maximum-cache-entries",
                        2048
                )
        );
    }

    @Override
    public String getIdentifier() {
        return "libreeconomy";
    }

    @Override
    public String getAuthor() {
        return "Space_Mex";
    }

    @Override
    public String getVersion() {
        return version;
    }

    /**
     * Prevents PlaceholderAPI reloads from unregistering
     * this internally managed expansion.
     */
    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(
            OfflinePlayer player,
            String params
    ) {

        String key = params.toLowerCase(Locale.ROOT);

        // Global placeholders do not require a player.
        String global = resolveGlobal(key);

        if (global != null) {
            return global;
        }

        // Returning null indicates an unknown placeholder.
        if (!PLAYER_PLACEHOLDERS.contains(key)) {
            return null;
        }

        if (player == null) {
            return unavailable;
        }

        var snapshot = cache.get(player.getUniqueId());

        if (snapshot == null
                || snapshot.account().isEmpty()) {

            return unavailable;
        }

        var account = snapshot.account().get();

        return switch (key) {

            case "balance", "wallet" -> Money.format(account.balance());

            case "balance_formatted", "wallet_formatted" -> currency.format(account.balance());

            case "checking" -> Money.format(account.checkingBalance());

            case "checking_formatted" -> currency.format(account.checkingBalance());

            case "savings" -> Money.format(account.savingsBalance());

            case "savings_formatted" -> currency.format(account.savingsBalance());

            case "debt" -> Money
                    .toMajor(account.checkingBalance())
                    .negate()
                    .max(BigDecimal.ZERO)
                    .setScale(Money.SCALE)
                    .toPlainString();

            case "has_debt" -> Boolean.toString(account.hasDebt());

            case "net_worth" -> Money
                    .toMajor(account.balance())
                    .add(Money.toMajor(
                            account.checkingBalance()
                    ))
                    .add(Money.toMajor(
                            account.savingsBalance()
                    ))
                    .toPlainString();

            case "payment_account" -> snapshot.preferences()
                    .map(preferences ->
                            preferences.paymentAccount().name()
                    )
                    .orElse(unavailable);

            case "accepts_payments" -> snapshot.preferences()
                    .map(preferences ->
                            Boolean.toString(
                                    !paymentPolicy.allowPlayerToggle()
                                            || preferences.acceptsPayments()
                            )
                    )
                    .orElse(unavailable);

            case "ignored_count" -> snapshot.preferences()
                    .map(preferences ->
                            Integer.toString(
                                    preferences
                                            .ignoredPlayers()
                                            .size()
                            )
                    )
                    .orElse(unavailable);

            default -> null;
        };
    }

    private String resolveGlobal(String key) {

        return switch (key) {

            case "checking_enabled" -> Boolean.toString(checkingEnabled);

            case "savings_enabled" -> Boolean.toString(savingsEnabled);

            case "payments_enabled" -> Boolean.toString(paymentPolicy.enabled());

            case "currency_symbol" -> currency.symbol();

            case "currency_singular" -> currency.singular();

            case "currency_plural" -> currency.plural();

            default -> null;
        };
    }

    public void shutdown() {

        try {
            unregister();

        } finally {
            cache.close();
        }
    }
}