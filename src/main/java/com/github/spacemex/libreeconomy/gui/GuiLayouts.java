package com.github.spacemex.libreeconomy.gui;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.math.BigDecimal;
import java.util.*;

public final class GuiLayouts {
    public record Item(Material material, String name, List<String> lore, String permission, Float modelData) {}

    public record Button(int slot, Item item, String action, long amount) {}

    public record Layout(int size, String title, Item filler, List<Button> buttons, List<Integer> entrySlots, Item entry) {}

    private final Map<String, Layout> layouts = new HashMap<>();

    public GuiLayouts(JavaPlugin plugin) throws Exception {
        File file = new File(plugin.getDataFolder(), "guis.yml");

        if (!file.exists()) {
            plugin.saveResource("guis.yml", false);
        }

        var config = new YamlConfiguration();

        config.load(file);

        load(config, "main", Set.of("NONE", "CHECKING", "SAVINGS", "HISTORY", "SETTINGS", "REFRESH", "CLOSE"));
        load(config, "account", Set.of("NONE", "DEPOSIT", "WITHDRAW", "OTHER_BANK", "MAIN", "CLOSE"));
        load(config, "amount", Set.of("NONE", "AMOUNT", "CUSTOM", "BACK", "MAIN", "CLOSE"));
        load(config, "history", Set.of("NONE", "PREVIOUS", "NEXT", "MAIN", "CLOSE"));
        load(config, "settings", Set.of("NONE", "TOGGLE", "CHANGE_SOURCE", "MAIN", "CLOSE"));
    }

    public Layout get(String name) {
        return Objects.requireNonNull(layouts.get(name), "Unknown GUI: " + name);
    }

    private void load(ConfigurationSection root, String id, Set<String> actions) {
        var section = required(root, id);

        int size = section.getInt("size");

        if (size < 9 || size > 54 || size % 9 != 0) {
            throw invalid(section, "size must be 9-54 and divisible by 9");
        }

        var slots = new HashSet<Integer>();
        var buttons = new ArrayList<Button>();
        var items = required(section, "items");

        for (String key : items.getKeys(false)) {
            var node = required(items, key);

            int slot = node.getInt("slot", -1);

            checkSlot(node, size, slot, slots);

            String action = node.getString("action", "NONE").toUpperCase(Locale.ROOT);

            if (!actions.contains(action)) {
                throw invalid(node, "Unknown action: " + action);
            }

            long amount = 0;

            if (action.equals("AMOUNT")) {
                try {
                    amount = new BigDecimal(node.getString("amount", "0")).movePointRight(2).longValueExact();

                    if (amount <= 0) {
                        throw new ArithmeticException();
                    }
                } catch (NumberFormatException | ArithmeticException e) {
                    throw invalid(node, "amount must be positive and have at most two decimal places");
                }
            }

            buttons.add(new Button(slot, item(node), action, amount));
        }

        List<Integer> entrySlots = List.of();

        Item entry = null;

        if (id.equals("history")) {
            entrySlots = List.copyOf(section.getIntegerList("entry-slots"));

            if (entrySlots.isEmpty()) {
                throw invalid(section, "history requires entry-slots");
            }

            for (int slot : entrySlots) {
                checkSlot(section, size, slot, slots);
            }

            entry = item(required(section, "entry"));
        }

        Item filler = section.isConfigurationSection("filler") ? item(required(section, "filler")) : null;

        layouts.put(id, new Layout(size, section.getString("title", "LibreEconomy"), filler, List.copyOf(buttons), entrySlots, entry));
    }

    private static Item item(ConfigurationSection section) {
        Material material = Material.matchMaterial(section.getString("material", ""));

        if (material == null || !material.isItem() || material.isAir()) {
            throw invalid(section, "Invalid item material");
        }

        Float model = null;

        if (section.contains("custom-model-data")) {
            if (!(section.get("custom-model-data") instanceof Number number)) {
                throw invalid(section, "custom-model-data must be numeric");
            }

            model = number.floatValue();

            if (!Float.isFinite(model)) {
                throw invalid(section, "Invalid model data");
            }
        }

        return new Item(material, section.getString("name", " "), List.copyOf(section.getStringList("lore")), section.getString("permission", ""), model);
    }

    private static ConfigurationSection required(ConfigurationSection root, String path) {
        var result = root.getConfigurationSection(path);

        if (result == null) {
            throw invalid(root, "Missing section: " + path);
        }

        return result;
    }

    private static void checkSlot(ConfigurationSection node, int size, int slot, Set<Integer> slots) {
        if (slot < 0 || slot >= size || !slots.add(slot)) {
            throw invalid(node, "Invalid or duplicate slot: " + slot);
        }
    }

    private static IllegalArgumentException invalid(ConfigurationSection node, String reason) {
        return new IllegalArgumentException("guis.yml: " + node.getCurrentPath() + ": " + reason);
    }
}
