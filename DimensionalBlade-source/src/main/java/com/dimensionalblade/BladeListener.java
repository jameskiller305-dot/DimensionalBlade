package com.dimensionalblade;

import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;

public final class BladeListener implements Listener {
    private final DimensionalBladePlugin plugin;

    public BladeListener(DimensionalBladePlugin plugin) {
        this.plugin = plugin;
    }

    /** Right-click: open the menu. Sneak + right-click: open the rift directly. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (!plugin.isBlade(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("dimensionalblade.use")) return;
        if (p.isSneaking()) plugin.rifts().open(p);
        else plugin.menus().openMain(p);
    }

    /** Hand-swap key (F) while holding the blade: Rift Collapse ultimate. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        // the item currently in the main hand ends up as "off hand item" in this event
        if (!plugin.isBlade(e.getOffHandItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("dimensionalblade.use")) return;
        plugin.ultimate().use(p);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof MenuManager.MenuHolder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        plugin.menus().handleClick(p, h, e.getSlot(), e.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof MenuManager.MenuHolder) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!plugin.menus().hasPrompt(p.getUniqueId())) return;
        e.setCancelled(true);
        String text = plugin.menus().plain(e);
        Bukkit.getScheduler().runTask(plugin, () -> plugin.menus().handlePrompt(p, text));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.menus().clear(e.getPlayer().getUniqueId());
    }
}
