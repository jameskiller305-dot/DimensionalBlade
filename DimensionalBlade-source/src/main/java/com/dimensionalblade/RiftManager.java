package com.dimensionalblade;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Opens, animates, and closes dimensional rifts. */
public final class RiftManager {
    /** Half-width / half-height of the rift ellipse. */
    private static final double A = 1.5, B = 2.0;

    private final DimensionalBladePlugin plugin;
    private final Map<UUID, Rift> rifts = new HashMap<>();
    private final Random rnd = new Random();
    private final BlockData fragment = Material.CRYING_OBSIDIAN.createBlockData();

    private static final class Rift {
        final UUID owner;
        final World world;
        final Location center;
        final Vector u;   // lateral axis (along the rift's width)
        final Vector n;   // normal (facing direction)
        final double groundY;
        final Dim dim;
        final Particle.DustOptions tint;
        int ticksLeft;
        int age;
        int retryAt;
        double scale = 1.0;
        boolean busy, traveling, closing;
        BukkitTask task;

        Rift(UUID owner, World world, Location center, Vector u, Vector n, double groundY, Dim dim, int ticks) {
            this.owner = owner;
            this.world = world;
            this.center = center;
            this.u = u;
            this.n = n;
            this.groundY = groundY;
            this.dim = dim;
            this.tint = Fx.tint(dim);
            this.ticksLeft = ticks;
        }
    }

    public RiftManager(DimensionalBladePlugin plugin) {
        this.plugin = plugin;
    }

    /* ------------------------------------------------------------------ open */

    public void open(Player p) {
        UUID id = p.getUniqueId();
        Destination dest = plugin.data().getCurrent(id);
        if (dest == null) {
            plugin.msg(p, "Set a destination first - right-click the blade to open the menu.");
            return;
        }
        long left = plugin.riftCooldownLeft(id);
        if (left > 0) {
            p.sendActionBar(Component.text("Dimensional Rift cooldown: " + ((left + 999) / 1000) + "s", NamedTextColor.RED));
            return;
        }
        if (rifts.containsKey(id)) return;

        double yaw = Math.toRadians(p.getLocation().getYaw());
        Vector dir = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        Vector u = new Vector(-dir.getZ(), 0, dir.getX());
        Location feet = p.getLocation();
        Location center = feet.clone().add(dir.clone().multiply(3.0)).add(0, 1.8, 0);

        int ticks = plugin.getConfig().getInt("rift.duration-seconds", 15) * 20;
        Rift r = new Rift(id, p.getWorld(), center, u, dir, feet.getY(), dest.dim(), ticks);
        rifts.put(id, r);
        plugin.startRiftCooldown(id);

        // Opening effects: purple lightning, cracked air, burst of energy.
        for (int i = 0; i < 3; i++) {
            Location g = center.clone().add((rnd.nextDouble() - 0.5) * 6, 0, (rnd.nextDouble() - 0.5) * 6);
            g.setY(r.groundY);
            lightning(r.world, g);
        }
        r.world.spawnParticle(Particle.DUST, center, 80, 0.3, B * 0.7, 0.3, 0, Fx.BRIGHT);
        r.world.spawnParticle(Particle.REVERSE_PORTAL, center, 80, 0.8, 1.5, 0.8, 0.2);
        r.world.playSound(center, Sound.BLOCK_END_PORTAL_SPAWN, 0.8f, 0.6f);
        r.world.playSound(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 1.4f);

        r.task = new BukkitRunnable() {
            @Override public void run() { tick(r); }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /* ------------------------------------------------------------------ tick */

    private void tick(Rift r) {
        r.age += 2;
        if (!r.traveling) r.ticksLeft -= 2;
        if (r.ticksLeft <= 0) {
            closeAnim(r, true);
            return;
        }

        int secs = (r.ticksLeft + 19) / 20;
        Location c = r.center.clone();
        r.scale = 1.0;

        if (secs <= 4) { // shaking and shrinking
            r.scale = Math.max(0.3, r.ticksLeft / 80.0);
            c.add((rnd.nextDouble() - 0.5) * 0.25, (rnd.nextDouble() - 0.5) * 0.25, (rnd.nextDouble() - 0.5) * 0.25);
        }

        drawCore(r, c, r.scale);
        drawExtras(r, c, r.scale);

        // Purple lightning frequency ramps up as the rift runs out.
        double chance = secs <= 4 ? 0.40 : secs <= 9 ? 0.22 : 0.04;
        if (rnd.nextDouble() < chance) {
            Location g = r.center.clone().add((rnd.nextDouble() - 0.5) * 8, 0, (rnd.nextDouble() - 0.5) * 8);
            g.setY(r.groundY);
            lightning(r.world, g);
        }

        // Sound: low distorted hum, getting nastier at the end.
        if (r.age % 20 == 0) {
            r.world.playSound(r.center, Sound.BLOCK_BEACON_AMBIENT, 1.0f, 0.5f);
            r.world.playSound(r.center, Sound.BLOCK_PORTAL_AMBIENT, 0.6f, 0.5f);
        }
        if (secs <= 4 && r.age % 6 == 0) {
            r.world.playSound(r.center, Sound.ENTITY_ENDERMAN_STARE, 0.5f, 0.5f + rnd.nextFloat() * 0.4f);
            r.world.playSound(r.center, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 0.5f);
        }

        if (!r.busy && !r.closing && r.age >= r.retryAt) checkEntry(r);
    }

    private Location pt(Location c, Rift r, double lat, double vert) {
        return c.clone().add(r.u.clone().multiply(lat)).add(0, vert, 0);
    }

    /** Edge outline + black void + window into the destination dimension. */
    private void drawCore(Rift r, Location c, double s) {
        World w = r.world;
        // violet edge
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI * 2 / 40;
            w.spawnParticle(Particle.DUST, pt(c, r, Math.cos(a) * A * s, Math.sin(a) * B * s), 1, 0, 0, 0, 0, Fx.VIOLET);
        }
        // void + destination window
        for (int i = 0; i < 26; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2;
            double rad = Math.sqrt(rnd.nextDouble()) * 0.95;
            Location l = pt(c, r, Math.cos(ang) * A * s * rad, Math.sin(ang) * B * s * rad);
            w.spawnParticle(Particle.DUST, l, 1, 0.05, 0.05, 0.05, 0, rnd.nextDouble() < 0.35 ? r.tint : Fx.BLACK);
        }
    }

    private void drawExtras(Rift r, Location c, double s) {
        World w = r.world;
        // spiral inward
        for (int arm = 0; arm < 3; arm++) {
            double prog = (r.age % 40) / 40.0;
            double rad = (1.0 - prog) * 1.3 + 0.05;
            double a = r.age * 0.25 + arm * Math.PI * 2 / 3;
            Location l = pt(c, r, Math.cos(a) * A * s * rad, Math.sin(a) * B * s * rad);
            w.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, Fx.BRIGHT);
            if (arm == 0) w.spawnParticle(Particle.REVERSE_PORTAL, l, 1, 0.05, 0.05, 0.05, 0.01);
        }
        // orbiting fragments of reality
        for (int i = 0; i < 4; i++) {
            double a = r.age * 0.07 + i * Math.PI / 2;
            Location l = pt(c, r, Math.cos(a) * (A + 0.6) * s, Math.sin(a) * (B + 0.5) * s);
            l.add(r.n.clone().multiply(Math.sin(a * 2) * 0.4));
            w.spawnParticle(Particle.BLOCK, l, 1, 0.02, 0.02, 0.02, 0, fragment);
        }
        // leaking black smoke
        if (rnd.nextDouble() < 0.2) {
            w.spawnParticle(Particle.LARGE_SMOKE, c, 1, 0.3, 0.6, 0.15, 0.01);
            w.spawnParticle(Particle.SQUID_INK, c, 1, 0.3, 0.6, 0.15, 0.01);
        }
        // small lightning crawling around the edge
        if (rnd.nextDouble() < 0.35) {
            double a = rnd.nextDouble() * Math.PI * 2;
            for (int i = 0; i < 7; i++) {
                a += 0.12;
                double j = 1 + (rnd.nextDouble() - 0.5) * 0.18;
                w.spawnParticle(Particle.ELECTRIC_SPARK, pt(c, r, Math.cos(a) * A * s * j, Math.sin(a) * B * s * j), 1, 0, 0, 0, 0);
            }
        }
    }

    private void lightning(World w, Location ground) {
        Location cur = ground.clone().add(0, 22, 0);
        for (int i = 0; i < 22; i++) {
            cur.add((rnd.nextDouble() - 0.5) * 0.9, -1, (rnd.nextDouble() - 0.5) * 0.9);
            w.spawnParticle(Particle.DUST, cur, 2, 0.05, 0.05, 0.05, 0, Fx.BRIGHT);
            if (i % 3 == 0) w.spawnParticle(Particle.ELECTRIC_SPARK, cur, 1, 0.1, 0.1, 0.1, 0.01);
        }
        w.spawnParticle(Particle.DUST, ground.clone().add(0, 0.2, 0), 18, 0.6, 0.1, 0.6, 0, Fx.VIOLET);
        w.playSound(ground, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.4f, 1.7f);
    }

    /* ----------------------------------------------------------------- entry */

    private void checkEntry(Rift r) {
        boolean others = plugin.getConfig().getBoolean("rift.allow-other-players", false);
        for (Player p : r.world.getPlayers()) {
            if (!others && !p.getUniqueId().equals(r.owner)) continue;
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR) continue;
            Vector rel = p.getLocation().toVector().add(new Vector(0, 0.9, 0)).subtract(r.center.toVector());
            double lat = rel.dot(r.u), nor = rel.dot(r.n), vert = rel.getY();
            double a = (A + 0.3) * r.scale, b = (B + 0.2) * r.scale;
            if (Math.abs(nor) <= 1.0 && (lat * lat) / (a * a) + (vert * vert) / (b * b) <= 1.0) {
                enter(r, p);
                return;
            }
        }
    }

    private void enter(Rift r, Player p) {
        Destination d = plugin.data().getCurrent(r.owner);
        World w = d == null ? null : d.dim().world();
        if (w == null) {
            plugin.msg(p, "That dimension isn't loaded on this server.");
            r.retryAt = r.age + 60;
            return;
        }
        r.busy = true;
        int cx = (int) Math.floor(d.x()) >> 4, cz = (int) Math.floor(d.z()) >> 4;
        w.getChunkAtAsync(cx, cz).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || r.closing) { r.busy = false; return; }
            Location safe = SafeSpot.find(w, d.x(), d.y(), d.z());
            if (safe == null) {
                plugin.msg(p, "The destination is unsafe (blocked, hazardous, or outside the world border). The rift refuses to open there.");
                r.busy = false;
                r.retryAt = r.age + 60;
                return;
            }
            beginTravel(r, p, safe);
        }));
    }

    private void beginTravel(Rift r, Player p, Location safe) {
        r.traveling = true;
        World w = r.world;
        // flash white and purple
        w.spawnParticle(Particle.DUST, r.center, 60, A * 0.6, B * 0.6, 0.3, 0, Fx.WHITE);
        w.spawnParticle(Particle.DUST, r.center, 60, A * 0.6, B * 0.6, 0.3, 0, Fx.VIOLET);
        w.spawnParticle(Particle.END_ROD, r.center, 25, A * 0.5, B * 0.5, 0.2, 0.05);
        w.playSound(r.center, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        w.playSound(r.center, Sound.BLOCK_END_PORTAL_FRAME_FILL, 1.0f, 0.5f);

        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                t++;
                if (!p.isOnline()) {
                    cancel();
                    closeAnim(r, false);
                    return;
                }
                // swirling particles around the player
                for (int i = 0; i < 4; i++) {
                    double a = t * 0.9 + i * Math.PI / 2;
                    Location l = p.getLocation().add(Math.cos(a) * 0.9, 0.2 + t * 0.25, Math.sin(a) * 0.9);
                    p.getWorld().spawnParticle(Particle.DUST, l, 2, 0.05, 0.05, 0.05, 0, i % 2 == 0 ? Fx.VIOLET : Fx.WHITE);
                    p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, l, 1, 0, 0, 0, 0.05);
                }
                if (t >= 7) {
                    cancel();
                    finishTravel(r, p, safe);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void finishTravel(Rift r, Player p, Location safe) {
        Location target = safe.clone();
        target.setYaw(p.getLocation().getYaw());
        target.setPitch(p.getLocation().getPitch());
        World from = p.getWorld();
        from.spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0, Fx.WHITE);
        closeAnim(r, false); // rift closes immediately after the player travels

        p.teleportAsync(target).thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!ok) {
                plugin.msg(p, "The rift failed to carry you through.");
                return;
            }
            World tw = p.getWorld();
            Location at = p.getLocation().add(0, 1, 0);
            tw.spawnParticle(Particle.DUST, at, 50, 0.5, 0.9, 0.5, 0, Fx.VIOLET);
            tw.spawnParticle(Particle.DUST, at, 30, 0.5, 0.9, 0.5, 0, Fx.WHITE);
            tw.spawnParticle(Particle.REVERSE_PORTAL, at, 60, 0.5, 0.9, 0.5, 0.3);
            tw.playSound(at, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.6f);
            tw.playSound(at, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.0f, 0.5f);

            // Passive: Speed I after teleporting
            int speed = plugin.getConfig().getInt("rift.speed-seconds", 3) * 20;
            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, speed, 0, false, true, true));

            plugin.data().addCharges(r.owner, 1);
            int need = plugin.getConfig().getInt("ultimate.required-rift-uses", 3);
            int have = plugin.data().getCharges(r.owner);
            Player owner = Bukkit.getPlayer(r.owner);
            if (owner != null) {
                if (have == need) plugin.msg(owner, "Rift Collapse is ready! Press the hand-swap key (F) while holding the blade.");
                else if (have < need) owner.sendActionBar(Component.text("Rift charge " + have + "/" + need, NamedTextColor.LIGHT_PURPLE));
            }
        }));
    }

    /* ----------------------------------------------------------------- close */

    /** Collapse animation. violent = timed out (bigger explosion). */
    private void closeAnim(Rift r, boolean violent) {
        if (r.closing) return;
        r.closing = true;
        rifts.remove(r.owner, r);
        if (r.task != null) r.task.cancel();

        World w = r.world;
        Location ground = r.center.clone();
        ground.setY(r.groundY + 0.1);
        final int frames = 14;
        final double startScale = r.scale;

        new BukkitRunnable() {
            int f = 0;
            @Override public void run() {
                f++;
                if (f < frames) {
                    double s = Math.max(0.02, startScale * (1.0 - f / (double) frames));
                    drawCore(r, r.center, s);
                    // purple shockwave spreading outward along the ground
                    double rad = f / (double) frames * 6.0;
                    for (int i = 0; i < 44; i++) {
                        double a = i * Math.PI * 2 / 44;
                        w.spawnParticle(Particle.DUST, ground.clone().add(Math.cos(a) * rad, 0, Math.sin(a) * rad), 1, 0, 0, 0, 0, Fx.VIOLET);
                    }
                    if (f == 1) w.playSound(r.center, Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 0.5f);
                    return;
                }
                // shrinks to a tiny glowing point...
                w.spawnParticle(Particle.END_ROD, r.center, 10, 0.05, 0.05, 0.05, 0.02);
                w.spawnParticle(Particle.DUST, r.center, 10, 0.05, 0.05, 0.05, 0, Fx.BRIGHT);
                // ...then everything goes dark with a final crack.
                w.spawnParticle(Particle.SQUID_INK, r.center, 30, 0.4, 0.7, 0.4, 0.05);
                w.spawnParticle(Particle.LARGE_SMOKE, r.center, 15, 0.3, 0.5, 0.3, 0.02);
                w.playSound(r.center, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.5f);
                w.playSound(r.center, Sound.ENTITY_ENDER_DRAGON_FLAP, 0.6f, 0.5f);
                if (violent) { // purple explosion of particles
                    w.spawnParticle(Particle.DUST, r.center, 160, 1.2, 1.8, 1.2, 0, Fx.VIOLET);
                    w.spawnParticle(Particle.PORTAL, r.center, 140, 1.0, 1.5, 1.0, 1.0);
                    w.spawnParticle(Particle.END_ROD, r.center, 40, 0.5, 0.8, 0.5, 0.3);
                    w.playSound(r.center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.5f);
                }
                cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public void closeAllNow() {
        for (Rift r : rifts.values()) {
            r.closing = true;
            if (r.task != null) r.task.cancel();
        }
        rifts.clear();
    }

    public boolean isNearActiveRift(Location loc, double radius) {
        double sq = radius * radius;
        for (Rift r : rifts.values()) {
            if (r.world.equals(loc.getWorld()) && r.center.distanceSquared(loc) <= sq) return true;
        }
        return false;
    }
}
