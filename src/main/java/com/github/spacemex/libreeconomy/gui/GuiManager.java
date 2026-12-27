package com.github.spacemex.libreeconomy.gui;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.NonNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Manages interactive inventory menus and their lifecycle.
 *
 * <p>Each menu is associated with a specific player and identified
 * through a custom inventory holder rather than its inventory title.</p>
 *
 * <p>Inventory interactions are canceled to prevent ordinary
 * item movement while a managed menu is open.</p>
 *
 * <p>Menu actions are deferred to a subsequent server tick,
 * allowing inventory navigation outside the inventory click event.</p>
 *
 * <p>All menu operations are intended to execute on the
 * Minecraft server thread.</p>
 *
 * @see GuiLayouts
 */
public final class GuiManager implements Listener, AutoCloseable {

    private final JavaPlugin plugin;
    private boolean closed;

    /**
     * Constructs the inventory menu manager.
     *
     * <p>The caller is responsible for registering this instance
     * as a Bukkit event listener.</p>
     *
     * @param plugin the owning plugin instance
     */
    public GuiManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Represents an individual player-owned inventory menu.
     *
     * <p>Stores the inventory instance, owner identifier,
     * registered slot actions, and interaction state.</p>
     *
     * <p>Menu identity is used to prevent callbacks from modifying
     * inventories that are no longer being viewed by their owner.</p>
     */
    public static final class Menu implements InventoryHolder {

        private final UUID owner;
        private final Inventory inventory;
        private final Map<Integer, Runnable> actions = new HashMap<>();

        private boolean queued;
        private boolean busy;

        /**
         * Creates an inventory associated with its owning player.
         *
         * @param plugin the owning plugin instance
         * @param player the menu owner
         * @param size   the number of inventory slots
         * @param title  the formatted inventory title
         */
        private Menu(JavaPlugin plugin, Player player, int size, String title) {
            owner = player.getUniqueId();
            inventory = plugin.getServer().createInventory(this, size, title);
        }

        @Override
        public @NonNull Inventory getInventory() {
            return inventory;
        }

        /**
         * Controls whether the menu accepts interactive actions.
         *
         * <p>Busy menus continue to prevent item movement but
         * do not execute registered button actions.</p>
         *
         * @param busy whether menu interaction should be suspended
         */
        public void setBusy(boolean busy) {
            this.busy = busy;
        }
    }

    /**
     * Creates and opens a new inventory menu for a player.
     *
     * <p>The inventory title is formatted using the supplied
     * placeholder values. Menu contents must be populated separately.</p>
     *
     * @param player the menu owner
     * @param layout the configured menu layout
     * @param values placeholder replacement values
     * @return the newly opened menu
     * @throws IllegalStateException if the manager has been closed
     */
    public Menu open(Player player, GuiLayouts.Layout layout, Map<String, String> values) {
        if (closed) {
            throw new IllegalStateException("GUI manager is closed");
        }

        Menu menu = new Menu(plugin, player, layout.size(), text(layout.title(), values));

        player.openInventory(menu.inventory);

        return menu;
    }

    /**
     * Determines whether a menu is still being viewed by its owner.
     *
     * <p>Checks manager lifecycle state, player availability,
     * ownership, and the identity of the open inventory holder.</p>
     *
     * <p>This check should be performed before rendering asynchronous
     * results or navigating from a previously opened menu.</p>
     *
     * @param player the expected menu owner
     * @param menu   the menu being validated
     * @return true if the supplied menu is still current
     */
    public boolean isCurrent(Player player, Menu menu) {
        return !closed && player.isOnline() && player.getUniqueId().equals(menu.owner) && player.getOpenInventory().getTopInventory().getHolder() == menu;
    }

    /**
     * Clears the menu contents and registered slot actions.
     *
     * <p>If the layout defines a filler item, every inventory
     * slot is populated with that decorative item.</p>
     *
     * @param menu   the menu being cleared
     * @param layout the associated menu layout
     * @param values placeholder replacement values
     */
    public void clear(Menu menu, GuiLayouts.Layout layout, Map<String, String> values) {
        menu.actions.clear();
        menu.inventory.clear();

        if (layout.filler() != null) {
            for (int i = 0; i < layout.size(); i++) {
                menu.inventory.setItem(i, stack(layout.filler(), values));
            }
        }
    }

    /**
     * Places a configured item into a menu slot.
     *
     * <p>The item's permission requirement is checked before
     * rendering. Interactive actions check the permission again
     * immediately before execution.</p>
     *
     * <p>A null action produces a non-interactive item and removes
     * any previously registered action for that slot.</p>
     *
     * @param player the player viewing the menu
     * @param menu   the destination menu
     * @param slot   the zero-based inventory slot
     * @param item   the configured item definition
     * @param values placeholder replacement values
     * @param action the optional action executed when clicked
     */
    public void put(Player player, Menu menu, int slot, GuiLayouts.Item item, Map<String, String> values, Runnable action) {
        if (!allowed(player, item)) {
            return;
        }

        menu.inventory.setItem(slot, stack(item, values));

        if (action != null) {
            menu.actions.put(slot, () -> {
                if (allowed(player, item)) {
                    action.run();
                }
            });
        } else {
            menu.actions.remove(slot);
        }
    }

    /**
     * Determines whether a player satisfies an item's permission requirement.
     *
     * @param player the player being evaluated
     * @param item   the configured item definition
     * @return true if no permission is required or the player possesses it
     */
    private boolean allowed(Player player, GuiLayouts.Item item) {
        return item.permission().isBlank() || player.hasPermission(item.permission());
    }

    /**
     * Constructs an inventory item from its configured definition.
     *
     * <p>Applies formatted names, lore, and optional floating-point
     * custom model data to the generated item metadata.</p>
     *
     * @param item   the configured item definition
     * @param values placeholder replacement values
     * @return the constructed inventory item
     */
    private ItemStack stack(GuiLayouts.Item item, Map<String, String> values) {
        ItemStack stack = new ItemStack(item.material());

        var meta = stack.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(text(item.name(), values));
            meta.setLore(item.lore().stream().map(line -> text(line, values)).toList());

            if (item.modelData() != null) {
                var component = meta.getCustomModelDataComponent();

                component.setFloats(List.of(item.modelData()));
                meta.setCustomModelDataComponent(component);
            }

            stack.setItemMeta(meta);
        }

        return stack;
    }

    /**
     * Formats a GUI text template.
     *
     * <p>Legacy color codes are translated before replacing
     * named placeholders enclosed in braces.</p>
     *
     * @param input  the text template
     * @param values placeholder replacement values
     * @return the formatted text
     */
    private static String text(String input, Map<String, String> values) {
        String result = ChatColor.translateAlternateColorCodes('&', input);

        for (var entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }

        return result;
    }

    /**
     * Handles clicks while a managed inventory menu is open.
     *
     * <p>All inventory clicks are cancelled, including interactions
     * with the player's inventory beneath the managed menu.</p>
     *
     * <p>Registered actions are executed only for ordinary left-clicks
     * on valid menu slots. Previously cancelled events, busy menus,
     * and menus with queued actions are ignored.</p>
     *
     * <p>Actions are deferred to a subsequent server tick. Menu
     * ownership and interaction state are checked again before
     * executing the registered action.</p>
     *
     * @param event the inventory click event
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) {
            return;
        }

        boolean previouslyCancelled = event.isCancelled();

        event.setCancelled(true); // Includes shift-clicks, hotbar swaps and bottom inventory clicks.

        if (previouslyCancelled || !(event.getWhoClicked() instanceof Player player) || !isCurrent(player, menu) || menu.busy || menu.queued || event.getClick() != ClickType.LEFT) {
            return;
        }

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= menu.inventory.getSize()) {
            return;
        }

        Runnable action = menu.actions.get(slot);

        if (action == null) {
            return;
        }

        menu.queued = true;

        try {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                menu.queued = false;

                if (!isCurrent(player, menu) || menu.busy || menu.actions.get(slot) != action) {
                    return;
                }

                try {
                    action.run();
                } catch (RuntimeException e) {
                    plugin.getLogger().log(Level.SEVERE, "GUI action failed", e);
                }
            });
        } catch (IllegalPluginAccessException ignored) {
            menu.queued = false;
        }
    }

    /**
     * Prevents inventory dragging while a managed menu is open.
     *
     * <p>The entire drag event is cancelled to prevent item movement
     * between the managed inventory and the player's inventory.</p>
     *
     * @param event the inventory drag event
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
    }

    /**
     * Closes the menu manager and currently open managed inventories.
     *
     * <p>Prevents new menus from being opened and invalidates
     * subsequent checks against previously created menus.</p>
     *
     * <p>Intended to be called during plugin shutdown on the
     * Minecraft server thread.</p>
     */
    @Override
    public void close() {
        closed = true;

        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) {
                player.closeInventory();
            }
        }
    }
}
