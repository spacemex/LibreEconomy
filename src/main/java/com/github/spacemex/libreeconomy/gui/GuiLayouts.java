package com.github.spacemex.libreeconomy.gui;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.math.BigDecimal;
import java.util.*;

/**
 * Loads and validates configurable inventory menu layouts.
 *
 * <p>Menu definitions are loaded from guis.yml during
 * initialization. Each layout defines its inventory size,
 * title, decorative items, interactive buttons, and actions.</p>
 *
 * <p>Configuration validation prevents invalid materials,
 * duplicate slots, unsupported actions, and invalid
 * preset monetary amounts.</p>
 *
 * <p>This class describes menu layouts without creating
 * inventories or executing banking operations.</p>
 *
 * @see GuiManager
 * @see BankGui
 */
public final class GuiLayouts {

    /**
     * Describes the appearance and permission requirement of a GUI item.
     *
     * <p>Names and lore may contain legacy color codes and named
     * placeholders that are resolved during inventory rendering.</p>
     *
     * @param material   the item material
     * @param name       the display name template
     * @param lore       the item lore templates
     * @param permission the required permission, or an empty string
     * @param modelData  optional floating-point custom model data
     */
    public record Item(Material material, String name, List<String> lore, String permission, Float modelData) {}

    /**
     * Associates a GUI item with an inventory slot and menu action.
     *
     * @param slot   the zero-based inventory slot
     * @param item   the displayed item definition
     * @param action the configured action identifier
     * @param amount the preset amount in minor currency units,
     *               or zero when unused
     */
    public record Button(int slot, Item item, String action, long amount) {}

    /**
     * Describes the configuration of an inventory menu.
     *
     * @param size       the number of inventory slots
     * @param title      the inventory title template
     * @param filler     the optional decorative filler item
     * @param buttons    the configured menu buttons
     * @param entrySlots slots reserved for dynamic history entries
     * @param entry      the history entry template, or null when unused
     */
    public record Layout(int size, String title, Item filler, List<Button> buttons, List<Integer> entrySlots, Item entry) {}

    private final Map<String, Layout> layouts = new HashMap<>();

    /**
     * Loads all supported banking menu layouts.
     *
     * <p>The bundled guis.yml resource is extracted when the
     * server's configuration file does not exist. Existing files
     * are not overwritten or automatically merged with defaults.</p>
     *
     * <p>Each menu is validated against its supported action set.</p>
     *
     * @param plugin the owning plugin instance
     * @throws Exception if configuration loading or validation fails
     */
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

    /**
     * Retrieves a previously loaded menu layout.
     *
     * @param name the layout identifier
     * @return the configured layout
     * @throws NullPointerException if the layout identifier is unknown
     */
    public Layout get(String name) {
        return Objects.requireNonNull(layouts.get(name), "Unknown GUI: " + name);
    }

    /**
     * Parses and validates an individual inventory layout.
     *
     * <p>Inventory sizes must be between nine and fifty-four slots
     * and divisible by nine. Button and history entry slots
     * must be unique and within the inventory bounds.</p>
     *
     * <p>Preset transfer amounts are converted from major to minor
     * currency units without rounding. Amounts must be positive
     * and exactly representable at the supported currency scale.</p>
     *
     * @param root    the root GUI configuration
     * @param id      the layout identifier
     * @param actions the supported action identifiers
     * @throws IllegalArgumentException if the layout is invalid
     */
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

    /**
     * Parses a configurable GUI item definition.
     *
     * <p>Materials must represent valid non-air items.
     * Optional custom model data must be numeric and finite.</p>
     *
     * @param section the item configuration section
     * @return the parsed item definition
     * @throws IllegalArgumentException if the item configuration is invalid
     */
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

    /**
     * Retrieves a required configuration section.
     *
     * @param root the parent configuration section
     * @param path the relative section path
     * @return the requested configuration section
     * @throws IllegalArgumentException if the section is missing
     */
    private static ConfigurationSection required(ConfigurationSection root, String path) {
        var result = root.getConfigurationSection(path);

        if (result == null) {
            throw invalid(root, "Missing section: " + path);
        }

        return result;
    }

    /**
     * Validates and reserves an inventory slot.
     *
     * <p>The supplied set tracks occupied slots and prevents
     * buttons and dynamic history entries from overlapping.</p>
     *
     * @param node  the associated configuration section
     * @param size  the inventory size
     * @param slot  the requested inventory slot
     * @param slots the set of previously reserved slots
     * @throws IllegalArgumentException if the slot is invalid or duplicated
     */
    private static void checkSlot(ConfigurationSection node, int size, int slot, Set<Integer> slots) {
        if (slot < 0 || slot >= size || !slots.add(slot)) {
            throw invalid(node, "Invalid or duplicate slot: " + slot);
        }
    }

    /**
     * Constructs a GUI configuration validation exception.
     *
     * <p>Includes the configuration path to help administrators
     * locate invalid settings within guis.yml.</p>
     *
     * @param node   the invalid configuration section
     * @param reason the validation failure description
     * @return the corresponding validation exception
     */
    private static IllegalArgumentException invalid(ConfigurationSection node, String reason) {
        return new IllegalArgumentException("guis.yml: " + node.getCurrentPath() + ": " + reason);
    }
}
