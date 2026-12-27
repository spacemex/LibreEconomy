package com.github.spacemex.libreeconomy.util;

import com.github.spacemex.libreeconomy.LibreEconomy;
import com.github.spacemex.libreeconomy.api.EconomyResult;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

/**
 * Loads, formats, and sends configurable plugin messages.
 *
 * <p>Messages are loaded from the server's messages.yml file.
 * Bundled resource messages provide fallback values for
 * configuration entries that are absent from the server file.</p>
 *
 * <p>Supports legacy Minecraft color codes using ampersands
 * and named placeholders enclosed in braces.</p>
 */
public final class Messages {

    private final YamlConfiguration configuration;

    /**
     * Initializes the plugin's message configuration.
     *
     * <p>The bundled messages.yml resource is extracted when
     * the server's message file does not already exist.</p>
     *
     * <p>Bundled defaults are loaded without overwriting
     * existing customized messages.</p>
     *
     * @param plugin the owning plugin instance
     * @throws IOException if an I/O failure occurs while
     *                     closing the bundled resource reader
     */
    public Messages(LibreEconomy plugin) throws IOException {
        File file = new File(plugin.getDataFolder(), "messages.yml");

        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }

        configuration = YamlConfiguration.loadConfiguration(file);

        try (var reader = new InputStreamReader(Objects.requireNonNull(plugin.getResource("messages.yml")), StandardCharsets.UTF_8)) {
            configuration.setDefaults(YamlConfiguration.loadConfiguration(reader));
        }
    }

    /**
     * Retrieves a formatted message with the configured plugin prefix.
     *
     * @param path         the message configuration path
     * @param placeholders alternating placeholder names and values
     * @return the prefixed and formatted message
     * @see #getRaw(String, String...)
     */
    public String get(String path, String... placeholders) {
        return ChatColor.translateAlternateColorCodes('&', configuration.getString("prefix", "")) + getRaw(path, placeholders);
    }

    /**
     * Retrieves a formatted message without the plugin prefix.
     *
     * <p>Placeholder arguments must be supplied as alternating
     * names and replacement values. Placeholder names should
     * not include surrounding braces.</p>
     *
     * <p>For example:</p>
     *
     * <pre>{@code
     * getRaw("balance.other", "player", "Steve", "balance", "$500.00");
     * }</pre>
     *
     * <p>Legacy color codes are translated before placeholder
     * values are inserted. Replacement values are not independently
     * translated.</p>
     *
     * <p>If the message is absent from both the server configuration
     * and bundled defaults, a missing-message diagnostic is returned.</p>
     *
     * @param path         the message configuration path
     * @param placeholders alternating placeholder names and values
     * @return the formatted message without a prefix
     * @throws IllegalArgumentException if the placeholder argument count is odd
     */
    public String getRaw(String path, String... placeholders) {
        if (placeholders.length % 2 != 0) {
            throw new IllegalArgumentException("Placeholders must contain key-value pairs.");
        }

        String message = configuration.getString(path, "&cMissing message: " + path);
        String formatted = ChatColor.translateAlternateColorCodes('&', message);

        for (int i = 0; i < placeholders.length; i += 2) {
            formatted = formatted.replace("{" + placeholders[i] + "}", placeholders[i + 1]);
        }

        return formatted;
    }

    /**
     * Sends a formatted message to a command sender.
     *
     * <p>The caller is responsible for invoking this method
     * from an appropriate server thread.</p>
     *
     * @param sender       the message recipient
     * @param path         the message configuration path
     * @param placeholders alternating placeholder names and values
     */
    public void send(CommandSender sender, String path, String... placeholders) {
        sender.sendMessage(get(path, placeholders));
    }

    /**
     * Sends the configured message associated with an economy result.
     *
     * <p>Result names are converted to lowercase and underscores
     * are replaced with hyphens to determine the configuration path.</p>
     *
     * <p>For example, INSUFFICIENT_FUNDS resolves to
     * {@code result.insufficient-funds}.</p>
     *
     * @param sender the message recipient
     * @param result the economy operation result
     */
    public void sendResult(CommandSender sender, EconomyResult result) {
        String path = "result." + result.name().toLowerCase(Locale.ROOT).replace('_', '-');

        send(sender, path);
    }
}