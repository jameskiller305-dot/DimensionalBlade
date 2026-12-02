package com.dimensionalblade;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

public final class DimensionalBladePlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private NamespacedKey bladeKey;
    private DataStore data;
    private RiftManager rifts;
    private UltimateManager ultimate;
    private MenuManager menus;

    private final Map<UUID, Long> riftCooldowns = new HashMap<>();
    private final Map<UUID, Long> ultCooldowns = new HashMap<>();
    private final Random rnd = new Random();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        bladeKey = new NamespacedKey(this, "dimensional_blade");
        data = new DataStore(this);
        data.load();
        rifts = new RiftManager(this);
        ultimate = new UltimateManager(this);
        menus = new MenuManager(this);

        Bukkit.getPluginManager().registerEvents(new BladeListener(this), this);
        var cmd = getCommand("dimblade");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        // Passive: Dimensional Resonance
        Bukkit.getScheduler().runTaskTimer(this, this::resonanceTick, 20L, 5L);
    }

    @Override
    public void onDisable() {
        if (rifts != null) rifts.closeAllNow();
        if (ultimate != null) ultimate.cancelAll();
        if (data != null) data.save();
    }

    /* ---------------------------------------------------------------- accessors */

    public DataStore data() { return data; }
    public RiftManager rifts() { return rifts; }
    public UltimateManager ultimate() { return ultimate; }
    public MenuManager menus() { return menus; }

    public void msg(Player p, String text) {
        p.sendMessage(Component.text("[Dimensional Blade] ", NamedTextColor.DARK_PURPLE)
                .append(Component.text(text, NamedTextColor.LIGHT_PURPLE)));
    }

    /* ---------------------------------------------------------------- cooldowns */

    public long riftCooldownLeft(UUID id) {
        return Math.max(0, riftCooldowns.getOrDefault(id, 0L) - System.currentTimeMillis());
    }

    public void startRiftCooldown(UUID id) {
        riftCooldowns.put(id, System.currentTimeMillis() + getConfig().getLong("rift.cooldown-seconds", 45) * 1000L);
    }

    public long ultCooldownLeft(UUID id) {
        return Math.max(0, ultCooldowns.getOrDefault(id, 0L) - System.currentTimeMillis());
    }

    public void startUltCooldown(UUID id) {
        ultCooldowns.put(id, System.currentTimeMillis() + getConfig().getLong("ultimate.cooldown-seconds", 100) * 1000L);
    }

    /* --------------------------------------------------------------------- item */

    public ItemStack createBlade() {
        ItemStack it = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta m = it.getItemMeta();
        m.displayName(Component.text("Dimensional Blade", NamedTextColor.DARK_PURPLE, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(line("Right-click: configure destination", NamedTextColor.GRAY));
        lore.add(line("Sneak + Right-click: open Dimensional Rift", NamedTextColor.GRAY));
        lore.add(line("Swap-hand key (F): Rift Collapse", NamedTextColor.GRAY));
        lore.add(Component.empty());
        lore.add(line("A blade that tears holes in reality.", NamedTextColor.DARK_PURPLE));
        m.lore(lore);
        m.getPersistentDataContainer().set(bladeKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    private Component line(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    public boolean isBlade(ItemStack it) {
        if (it == null || it.getType() != Material.NETHERITE_SWORD || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(bladeKey, PersistentDataType.BYTE);
    }

    /* ---------------------------------------------------------- passive: resonance */

    private void resonanceTick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerInventory inv = p.getInventory();
            boolean near = rifts.isNearActiveRift(p.getLocation(), 8.0);
            int held = inv.getHeldItemSlot();
            boolean holdingBlade = false;

            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (!isBlade(it)) continue;
                if (i == held) holdingBlade = true;
                boolean want = near && i == held; // glows brighter near an active rift
                ItemMeta m = it.getItemMeta();
                boolean cur = m.hasEnchantmentGlintOverride() && m.getEnchantmentGlintOverride();
                if (cur != want) {
                    m.setEnchantmentGlintOverride(want ? Boolean.TRUE : null);
                    it.setItemMeta(m);
                    inv.setItem(i, it);
                }
            }

            if (!holdingBlade || p.isDead()) continue;
            int count = near ? 3 : (rnd.nextInt(4) == 0 ? 1 : 0);
            if (count == 0) continue;
            Location base = bladeLocation(p);
            for (int i = 0; i < count; i++) {
                Location l = base.clone().add((rnd.nextDouble() - 0.5) * 0.6, (rnd.nextDouble() - 0.5) * 0.8, (rnd.nextDouble() - 0.5) * 0.6);
                p.getWorld().spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, Fx.VIOLET);
                if (near) p.getWorld().spawnParticle(Particle.END_ROD, l, 1, 0.02, 0.02, 0.02, 0.01);
            }
        }
    }

    private Location bladeLocation(Player p) {
        double yaw = Math.toRadians(p.getLocation().getYaw());
        Vector fwd = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector right = new Vector(-Math.cos(yaw), 0, -Math.sin(yaw)); // player's right-hand side
        return p.getLocation().add(0, 1.2, 0).add(right.multiply(0.55)).add(fwd.multiply(0.5));
    }

    /* ------------------------------------------------------------------ command */

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (a.length == 0) {
            s.sendMessage(Component.text("/dimblade give [player] | set <x> <y> <z> <overworld|nether|end> | reload", NamedTextColor.LIGHT_PURPLE));
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "give" -> {
                if (!s.hasPermission("dimensionalblade.give")) { s.sendMessage(Component.text("No permission.", NamedTextColor.RED)); return true; }
                Player target = a.length > 1 ? Bukkit.getPlayer(a[1]) : (s instanceof Player pl ? pl : null);
                if (target == null) { s.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                target.getInventory().addItem(createBlade()).values()
                        .forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
                s.sendMessage(Component.text("Gave the Dimensional Blade to " + target.getName() + ".", NamedTextColor.LIGHT_PURPLE));
            }
            case "set" -> {
                if (!(s instanceof Player p)) { s.sendMessage("Players only."); return true; }
                if (a.length != 5) { msg(p, "Usage: /dimblade set <x> <y> <z> <overworld|nether|end>"); return true; }
                try {
                    double x = Double.parseDouble(a[1]), y = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
                    Dim d = switch (a[4].toLowerCase(Locale.ROOT)) {
                        case "overworld" -> Dim.OVERWORLD;
                        case "nether" -> Dim.NETHER;
                        case "end", "the_end" -> Dim.END;
                        default -> throw new IllegalArgumentException();
                    };
                    data.setDim(p.getUniqueId(), d);
                    data.setCoords(p.getUniqueId(), x, y, z);
                    msg(p, "Destination set: " + data.getCurrent(p.getUniqueId()).pretty());
                } catch (IllegalArgumentException ex) {
                    msg(p, "Usage: /dimblade set <x> <y> <z> <overworld|nether|end>");
                }
            }
            case "reload" -> {
                if (!s.hasPermission("dimensionalblade.reload")) { s.sendMessage(Component.text("No permission.", NamedTextColor.RED)); return true; }
                reloadConfig();
                s.sendMessage(Component.text("Config reloaded.", NamedTextColor.LIGHT_PURPLE));
            }
            default -> s.sendMessage(Component.text("Unknown subcommand.", NamedTextColor.RED));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            for (String o : List.of("give", "set", "reload")) if (o.startsWith(a[0].toLowerCase(Locale.ROOT))) out.add(o);
        } else if (a.length == 2 && a[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (a.length == 5 && a[0].equalsIgnoreCase("set")) {
            out.addAll(List.of("overworld", "nether", "end"));
        }
        return out;
    }
}
