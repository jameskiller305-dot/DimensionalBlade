package com.dimensionalblade;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Right-click configuration menu, chat prompts and saved destinations. */
public final class MenuManager {
    public enum MenuType { MAIN, SAVED }

    public static final class MenuHolder implements InventoryHolder {
        public final MenuType type;
        public final List<String> names = new ArrayList<>();
        private Inventory inv;

        MenuHolder(MenuType type) { this.type = type; }

        @Override public Inventory getInventory() { return inv; }
    }

    private enum Prompt { COORDS, NAME }

    private static final int SLOT_COORDS = 10, SLOT_OW = 12, SLOT_NETHER = 13, SLOT_END = 14,
            SLOT_OPEN = 16, SLOT_SAVE = 21, SLOT_SAVED = 23, SLOT_BACK = 49;

    private final DimensionalBladePlugin plugin;
    private final Map<UUID, Prompt> pending = new ConcurrentHashMap<>();

    public MenuManager(DimensionalBladePlugin plugin) {
        this.plugin = plugin;
    }

    /* ---------------------------------------------------------------- helpers */

    private ItemStack icon(Material m, String name, NamedTextColor color, boolean glow, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Component.text(s, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        if (glow) meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        return it;
    }

    /* ------------------------------------------------------------------- menus */

    public void openMain(Player p) {
        UUID id = p.getUniqueId();
        MenuHolder h = new MenuHolder(MenuType.MAIN);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("Dimensional Blade", NamedTextColor.DARK_PURPLE));
        h.inv = inv;

        ItemStack pane = icon(Material.PURPLE_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY, false);
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);

        Destination cur = plugin.data().getCurrent(id);
        Dim dim = plugin.data().getDim(id);

        inv.setItem(SLOT_COORDS, icon(Material.COMPASS, "Step 1 - Set Coordinates", NamedTextColor.LIGHT_PURPLE, false,
                cur == null ? "Not set yet" : String.format(Locale.ROOT, "Saved: %.1f, %.1f, %.1f", cur.x(), cur.y(), cur.z()),
                "", "Click, then type X Y Z in chat.", "Type 'here' to use your current position."));

        int[] slots = {SLOT_OW, SLOT_NETHER, SLOT_END};
        for (int i = 0; i < 3; i++) {
            Dim d = Dim.values()[i];
            boolean sel = d == dim;
            inv.setItem(slots[i], icon(d.icon(), "Step 2 - " + d.display(), sel ? NamedTextColor.GREEN : NamedTextColor.WHITE, sel,
                    sel ? "Selected" : "Click to select"));
        }

        inv.setItem(SLOT_OPEN, icon(Material.ENDER_EYE, "Step 3 - Open Rift", NamedTextColor.DARK_PURPLE, true,
                cur == null ? "Set coordinates first." : "Destination: " + cur.pretty(),
                "", "Tip: sneak + right-click the blade", "opens a rift instantly."));
        inv.setItem(SLOT_SAVE, icon(Material.NAME_TAG, "Save Destination", NamedTextColor.YELLOW, false,
                "Name the current destination", "e.g. Secret Base, End Portal, Spawn"));
        inv.setItem(SLOT_SAVED, icon(Material.BOOK, "Saved Destinations", NamedTextColor.AQUA, false,
                plugin.data().getSaved(id).size() + " saved"));
        p.openInventory(inv);
    }

    public void openSaved(Player p) {
        UUID id = p.getUniqueId();
        MenuHolder h = new MenuHolder(MenuType.SAVED);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("Saved Destinations", NamedTextColor.DARK_PURPLE));
        h.inv = inv;
        int slot = 0;
        for (Map.Entry<String, Destination> e : plugin.data().getSaved(id).entrySet()) {
            if (slot >= 45) break;
            h.names.add(e.getKey());
            inv.setItem(slot++, icon(e.getValue().dim().icon(), e.getKey(), NamedTextColor.LIGHT_PURPLE, false,
                    e.getValue().pretty(), "", "Left-click: load", "Right-click: delete"));
        }
        inv.setItem(SLOT_BACK, icon(Material.ARROW, "Back", NamedTextColor.WHITE, false));
        p.openInventory(inv);
    }

    public void handleClick(Player p, MenuHolder h, int slot, ClickType click) {
        UUID id = p.getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (h.type == MenuType.MAIN) {
                switch (slot) {
                    case SLOT_COORDS -> prompt(p, Prompt.COORDS,
                            "Type the coordinates in chat as: X Y Z   (or 'here', or 'cancel').");
                    case SLOT_OW -> { plugin.data().setDim(id, Dim.OVERWORLD); openMain(p); }
                    case SLOT_NETHER -> { plugin.data().setDim(id, Dim.NETHER); openMain(p); }
                    case SLOT_END -> { plugin.data().setDim(id, Dim.END); openMain(p); }
                    case SLOT_OPEN -> {
                        p.closeInventory();
                        plugin.rifts().open(p);
                    }
                    case SLOT_SAVE -> {
                        if (plugin.data().getCurrent(id) == null) plugin.msg(p, "Set coordinates before saving a destination.");
                        else prompt(p, Prompt.NAME, "Type a name for this destination in chat (or 'cancel').");
                    }
                    case SLOT_SAVED -> openSaved(p);
                    default -> { }
                }
            } else {
                if (slot == SLOT_BACK) { openMain(p); return; }
                if (slot < 0 || slot >= h.names.size()) return;
                String name = h.names.get(slot);
                Destination d = plugin.data().getSaved(id).get(name);
                if (d == null) return;
                if (click.isRightClick()) {
                    plugin.data().removeSaved(id, name);
                    plugin.msg(p, "Deleted '" + name + "'.");
                    openSaved(p);
                } else {
                    plugin.data().load(id, d);
                    plugin.msg(p, "Loaded '" + name + "': " + d.pretty());
                    openMain(p);
                }
            }
        });
    }

    /* ------------------------------------------------------------------ prompts */

    private void prompt(Player p, Prompt type, String text) {
        p.closeInventory();
        pending.put(p.getUniqueId(), type);
        plugin.msg(p, text);
    }

    public boolean hasPrompt(UUID id) { return pending.containsKey(id); }

    public void clear(UUID id) { pending.remove(id); }

    /** Called on the main thread with the plain chat text of a player who has a pending prompt. */
    public void handlePrompt(Player p, String text) {
        UUID id = p.getUniqueId();
        Prompt type = pending.get(id);
        if (type == null) return;
        text = text.trim();
        if (text.equalsIgnoreCase("cancel")) {
            pending.remove(id);
            plugin.msg(p, "Cancelled.");
            openMain(p);
            return;
        }

        if (type == Prompt.COORDS) {
            if (text.equalsIgnoreCase("here")) {
                Location l = p.getLocation();
                plugin.data().setDim(id, Dim.of(l.getWorld()));
                plugin.data().setCoords(id, l.getX(), l.getY(), l.getZ());
            } else {
                String[] t = text.replace(',', ' ').split("\\s+");
                double[] v = new double[3];
                try {
                    if (t.length != 3) throw new NumberFormatException();
                    for (int i = 0; i < 3; i++) v[i] = Double.parseDouble(t[i]);
                } catch (NumberFormatException ex) {
                    plugin.msg(p, "Please type three numbers like: 100 64 -250  (or 'here' / 'cancel').");
                    return;
                }
                plugin.data().setCoords(id, v[0], v[1], v[2]);
            }
            pending.remove(id);
            plugin.msg(p, "Coordinates saved: " + plugin.data().getCurrent(id).pretty()
                    + ". Now pick the dimension in the menu.");
            openMain(p);
        } else { // NAME
            String name = text.replace(".", "").replaceAll("\\s+", " ").trim();
            if (name.length() > 24) name = name.substring(0, 24).trim();
            if (name.isEmpty()) {
                plugin.msg(p, "That name is empty - try another (or 'cancel').");
                return;
            }
            Map<String, Destination> saved = plugin.data().getSaved(id);
            int max = plugin.getConfig().getInt("max-saved-destinations", 45);
            if (!saved.containsKey(name) && saved.size() >= max) {
                plugin.msg(p, "You've hit the saved destination limit (" + max + "). Delete one first.");
                pending.remove(id);
                openSaved(p);
                return;
            }
            Destination cur = plugin.data().getCurrent(id);
            if (cur == null) { pending.remove(id); return; }
            plugin.data().putSaved(id, name, cur);
            pending.remove(id);
            plugin.msg(p, "Saved '" + name + "': " + cur.pretty());
            openMain(p);
        }
    }

    public String plain(AsyncChatEvent e) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
    }
}
