package com.github.spacemex.libreeconomy.integration.placeholderapi;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.config.policy.PaymentPolicy;
import com.github.spacemex.libreeconomy.util.CurrencyFormat;
import com.github.spacemex.libreeconomy.util.Money;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jspecify.annotations.NonNull;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;

/**
 * Internal PlaceholderAPI expansion for LibreEconomy.
 *
 * <p>Provides placeholders for account balances, outstanding debt,
 * net worth, payment preferences, and global economy settings.</p>
 *
 * <p>Player-specific data is obtained from asynchronously refreshed
 * snapshots rather than synchronous database queries.</p>
 *
 * <p>Placeholder values are intended for presentation purposes.
 * Cached balances and preferences must not be used to authorize
 * monetary transactions.</p>
 *
 * <p>The expansion uses the libreeconomy identifier and remains
 * registered across PlaceholderAPI reloads.</p>
 *
 * @see PlaceholderSnapshotCache
 * @see PlaceholderIntegration
 */
public final class LibreEconomyExpansion extends PlaceholderExpansion {

    /**
     * Supported placeholders requiring an associated player
     * and an available economy account snapshot.
     *
     * <p>Global configuration placeholders are resolved separately.</p>
     */
    private static final Set<String> PLAYER_PLACEHOLDERS = Set.of("balance", "balance_formatted", "wallet", "wallet_formatted", "checking", "checking_formatted", "savings", "savings_formatted", "debt",
            "has_debt", "net_worth", "payment_account", "accepts_payments", "ignored_count");

    private final PlaceholderSnapshotCache cache;
    private final CurrencyFormat currency;
    private final PaymentPolicy paymentPolicy;

    private final String version;
    private final String unavailable;

    private final boolean checkingEnabled;
    private final boolean savingsEnabled;

    /**
     * Constructs the internal economy placeholder expansion.
     *
     * <p>Captures the economy configuration and initializes the
     * asynchronously refreshed player snapshot cache.</p>
     *
     * <p>Construction does not register the expansion with
     * PlaceholderAPI.</p>
     *
     * @param plugin the owning plugin instance
     * @throws IllegalArgumentException if snapshot cache settings are invalid
     */
    public LibreEconomyExpansion(LibreEconomy plugin) {
        var economyConfig = plugin.getEconomyConfig();
        var settings = plugin.getIntegrationConfig().placeholder();
        this.currency = economyConfig.currency();
        this.paymentPolicy = economyConfig.paymentPolicy();
        this.version = plugin.getDescription().getVersion();
        this.unavailable = settings.unavailableValue();
        this.checkingEnabled = economyConfig.checkingEnabled();
        this.savingsEnabled = economyConfig.savingsEnabled();
        this.cache = new PlaceholderSnapshotCache(plugin.getAPI(), plugin.getPaymentAPI(), plugin.getLogger(), settings.refreshSeconds(), settings.maximumCacheEntries());
    }

    /**
     * Returns the namespace used by LibreEconomy placeholders.
     *
     * @return the libreeconomy placeholder identifier
     */
    @Override
    public @NonNull String getIdentifier() {
        return "libreeconomy";
    }

    @Override
    public @NonNull String getAuthor() {
        return "Space_Mex";
    }

    @Override
    public @NonNull String getVersion() {
        return version;
    }

    /**
     * Determines whether the expansion survives PlaceholderAPI reloads.
     *
     * <p>The expansion lifecycle is managed by LibreEconomy rather
     * than PlaceholderAPI's external expansion loader.</p>
     *
     * @return true to retain the internally managed expansion
     */
    @Override
    public boolean persist() {
        return true;
    }

    /**
     * Resolves a LibreEconomy placeholder request.
     *
     * <p>Placeholder identifiers are matched case-insensitively.
     * Global configuration placeholders do not require a player.</p>
     *
     * <p>Player-specific placeholders use cached account and payment
     * preference snapshots. Missing snapshots may trigger an
     * asynchronous refresh without waiting for database results.</p>
     *
     * <p>Recognized placeholders whose required data is unavailable
     * return the configured unavailable value. Unknown placeholder
     * identifiers return null.</p>
     *
     * <p>Raw monetary placeholders return decimal values in major
     * currency units. Formatted monetary placeholders additionally
     * apply the configured currency symbol.</p>
     *
     * <p>Stored checking and savings balances remain visible even
     * when their corresponding account types are disabled.</p>
     *
     * @param player the associated player, or null for global requests
     * @param params the requested placeholder identifier
     * @return the resolved placeholder value, unavailable value,
     * or null for an unknown identifier
     */
    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String key = params.toLowerCase(Locale.ROOT);
        String global = resolveGlobal(key);

        if (global != null) {
            return global;
        }

        if (!PLAYER_PLACEHOLDERS.contains(key)) {
            return null;
        }

        if (player == null) {
            return unavailable;
        }

        var snapshot = cache.get(player.getUniqueId());

        if (snapshot == null || snapshot.account().isEmpty()) {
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
            case "debt" -> Money.toMajor(account.checkingBalance()).negate().max(BigDecimal.ZERO).setScale(Money.SCALE).toPlainString();
            case "has_debt" -> Boolean.toString(account.hasDebt());
            case "net_worth" ->
                    Money.toMajor(account.balance()).add(Money.toMajor(account.checkingBalance())).add(Money.toMajor(account.savingsBalance())).toPlainString();
            case "payment_account" -> snapshot.preferences().map(preferences -> preferences.paymentAccount().name()).orElse(unavailable);
            case "accepts_payments" ->
                    snapshot.preferences().map(preferences -> Boolean.toString(!paymentPolicy.allowPlayerToggle() || preferences.acceptsPayments())).orElse(unavailable);
            case "ignored_count" ->
                    snapshot.preferences().map(preferences -> Integer.toString(preferences.ignoredPlayers().size())).orElse(unavailable);
            default -> null;
        };
    }

    /**
     * Resolves placeholders that do not require player-specific data.
     *
     * <p>Values are obtained from the economy configuration captured
     * during expansion initialization.</p>
     *
     * @param key the normalized placeholder identifier
     * @return the global configuration value, or null if unrecognized
     */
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

    /**
     * Unregisters the expansion and releases its cached snapshots.
     *
     * <p>The snapshot cache is closed even if expansion
     * unregistration fails.</p>
     */
    public void shutdown() {
        try {
            unregister();
        } finally {
            closeCache();
        }
    }

    /**
     * Releases the player snapshot cache without modifying
     * PlaceholderAPI expansion registration.
     */
    void closeCache() {
        cache.close();
    }
}