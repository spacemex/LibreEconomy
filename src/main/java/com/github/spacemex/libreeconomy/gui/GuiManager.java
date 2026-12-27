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
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

public final class GuiManager implements Listener, AutoCloseable {

    private final JavaPlugin plugin;
    private boolean closed;

    public GuiManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public static final class Menu implements InventoryHolder {

        private final UUID owner;
        private final Inventory inventory;
        private final Map<Integer, Runnable> actions = new HashMap<>();

        private boolean queued;
        private boolean busy;

        private Menu(JavaPlugin plugin, Player player, int size, String title) {
            owner = player.getUniqueId();
            inventory = plugin.getServer().createInventory(this, size, title);
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        public void setBusy(boolean busy) {
            this.busy = busy;
        }
    }

    public Menu open(Player player, GuiLayouts.Layout layout, Map<String, String> values) {
        if (closed) {
            throw new IllegalStateException("GUI manager is closed");
        }

        Menu menu = new Menu(plugin, player, layout.size(), text(layout.title(), values));

        player.openInventory(menu.inventory);

        return menu;
    }

    public boolean isCurrent(Player player, Menu menu) {
        return !closed && player.isOnline() && player.getUniqueId().equals(menu.owner) && player.getOpenInventory().getTopInventory().getHolder() == menu;
    }

    public void clear(Menu menu, GuiLayouts.Layout layout, Map<String, String> values) {
        menu.actions.clear();
        menu.inventory.clear();

        if (layout.filler() != null) {
            for (int i = 0; i < layout.size(); i++) {
                menu.inventory.setItem(i, stack(layout.filler(), values));
            }
        }
    }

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

    private boolean allowed(Player player, GuiLayouts.Item item) {
        return item.permission().isBlank() || player.hasPermission(item.permission());
    }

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

    private static String text(String input, Map<String, String> values) {
        String result = ChatColor.translateAlternateColorCodes('&', input);

        for (var entry : values.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }

        return result;
    }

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

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            menu.queued = false;

            if (!isCurrent(player, menu) || menu.busy) {
                return;
            }

            try {
                action.run();
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "GUI action failed", e);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
    }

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
