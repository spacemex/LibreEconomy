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

public final class Messages {

    private final YamlConfiguration configuration;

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

    public String get(String path, String... placeholders) {
        return ChatColor.translateAlternateColorCodes('&', configuration.getString("prefix", "")) + getRaw(path, placeholders);
    }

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

    public void send(CommandSender sender, String path, String... placeholders) {
        sender.sendMessage(get(path, placeholders));
    }

    public void sendResult(CommandSender sender, EconomyResult result) {
        String path = "result." + result.name().toLowerCase(Locale.ROOT).replace('_', '-');

        send(sender, path);
    }
}