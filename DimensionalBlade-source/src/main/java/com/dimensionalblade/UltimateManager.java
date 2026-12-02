package com.dimensionalblade;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** Ultimate: Rift Collapse. */
public final class UltimateManager {
    private final DimensionalBladePlugin plugin;
    private final Random rnd = new Random();
    private final List<BukkitTask> running = new ArrayList<>();

    public UltimateManager(DimensionalBladePlugin plugin) {
        this.plugin = plugin;
    }

    public void use(Player p) {
        UUID id = p.getUniqueId();
        int need = plugin.getConfig().getInt("ultimate.required-rift-uses", 3);
        int have = plugin.data().getCharges(id);
        if (have < need) {
            p.sendActionBar(Component.text("Rift Collapse needs " + need + " successful rift uses (" + have + "/" + need + ")", NamedTextColor.RED));
            return;
        }
        long left = plugin.ultCooldownLeft(id);
        if (left > 0) {
            p.sendActionBar(Component.text("Rift Collapse cooldown: " + ((left + 999) / 1000) + "s", NamedTextColor.RED));
            return;
        }
        if (plugin.getConfig().getBoolean("ultimate.consume-uses", true)) plugin.data().addCharges(id, -need);
        plugin.startUltCooldown(id);

        final double radius = plugin.getConfig().getDouble("ultimate.radius", 8.0);
        final int totalTicks = plugin.getConfig().getInt("ultimate.duration-seconds", 5) * 20;
        final double tickDmg = plugin.getConfig().getDouble("ultimate.tick-damage", 2.0);
        final double finalDmg = plugin.getConfig().getDouble("ultimate.final-damage", 8.0);
        final boolean hitPlayers = plugin.getConfig().getBoolean("ultimate.hit-players", true);

        final World w = p.getWorld();
        final Location ground = p.getLocation().clone();
        final Location core = ground.clone().add(0, 1.4, 0);

        // The slam
        w.spawnParticle(Particle.EXPLOSION_EMITTER, ground, 1);
        w.spawnParticle(Particle.DUST, ground.clone().add(0, 0.2, 0), 120, 1.5, 0.1, 1.5, 0, Fx.VIOLET);
        w.playSound(ground, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.6f);
        w.playSound(ground, Sound.BLOCK_END_PORTAL_SPAWN, 1.0f, 0.5f);
        w.playSound(ground, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 0.6f);

        BukkitTask task = new BukkitRunnable() {
            int t = 0;

            @Override public void run() {
                t += 2;

                // visuals: rotating ground rings that tighten, vertical tear in the middle
                double ringRad = radius * (1.0 - 0.6 * t / totalTicks);
                for (int i = 0; i < 48; i++) {
                    double a = i * Math.PI * 2 / 48 + t * 0.15;
                    w.spawnParticle(Particle.DUST, ground.clone().add(Math.cos(a) * ringRad, 0.15, Math.sin(a) * ringRad), 1, 0, 0, 0, 0, Fx.VIOLET);
                }
                for (int arm = 0; arm < 4; arm++) {
                    double prog = ((t + arm * 10) % 40) / 40.0;
                    double rad = radius * (1 - prog);
                    double a = t * 0.2 + arm * Math.PI / 2 + prog * 3;
                    Location l = ground.clone().add(Math.cos(a) * rad, 0.3 + prog * 1.5, Math.sin(a) * rad);
                    w.spawnParticle(Particle.DUST, l, 2, 0.05, 0.05, 0.05, 0, Fx.BRIGHT);
                    w.spawnParticle(Particle.REVERSE_PORTAL, l, 1, 0, 0, 0, 0.05);
                }
                for (int i = 0; i < 30; i++) {
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = Math.sqrt(rnd.nextDouble());
                    Location l = core.clone().add(Math.cos(ang) * 1.3 * rad, Math.sin(ang) * 2.4 * rad, 0.0);
                    w.spawnParticle(Particle.DUST, l, 1, 0.05, 0.05, 0.3, 0, rnd.nextDouble() < 0.3 ? Fx.VIOLET : Fx.BLACK);
                }
                if (rnd.nextDouble() < 0.4) w.spawnParticle(Particle.LARGE_SMOKE, core, 2, 0.4, 0.8, 0.4, 0.02);
                if (t % 20 == 0) {
                    w.playSound(ground, Sound.BLOCK_BEACON_AMBIENT, 1.2f, 0.5f);
                    w.playSound(ground, Sound.ENTITY_ENDERMAN_STARE, 0.6f, 0.5f);
                }

                // pull + damage
                boolean damageTick = t % 10 == 0;
                for (LivingEntity e : w.getNearbyLivingEntities(ground, radius, radius, radius)) {
                    if (!isEnemy(e, p, hitPlayers)) continue;
                    Vector toward = ground.toVector().subtract(e.getLocation().toVector());
                    double dist = toward.length();
                    if (dist > 0.8) {
                        double pull = Math.min(0.7, 0.2 + dist * 0.06);
                        e.setVelocity(toward.normalize().multiply(pull).setY(0.1));
                    }
                    if (damageTick) e.damage(tickDmg, p);
                }

                if (t >= totalTicks) {
                    implode();
                    cancel();
                }
            }

            private void implode() {
                for (LivingEntity e : w.getNearbyLivingEntities(ground, radius, radius, radius)) {
                    if (isEnemy(e, p, hitPlayers)) e.damage(finalDmg, p);
                }
                w.spawnParticle(Particle.DUST, core, 250, 1.8, 2.0, 1.8, 0, Fx.VIOLET);
                w.spawnParticle(Particle.PORTAL, core, 200, 1.5, 1.8, 1.5, 1.2);
                w.spawnParticle(Particle.END_ROD, core, 60, 0.6, 0.8, 0.6, 0.4);
                w.spawnParticle(Particle.SQUID_INK, core, 40, 0.8, 1.0, 0.8, 0.1);
                w.spawnParticle(Particle.EXPLOSION_EMITTER, core, 1);
                for (int i = 0; i < 60; i++) { // outward shockwave
                    double a = i * Math.PI * 2 / 60;
                    for (double rr = 1; rr <= radius; rr += 1.6) {
                        w.spawnParticle(Particle.DUST, ground.clone().add(Math.cos(a) * rr, 0.2, Math.sin(a) * rr), 1, 0, 0, 0, 0, Fx.VIOLET);
                    }
                }
                w.playSound(core, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.5f);
                w.playSound(core, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.4f);
                w.playSound(core, Sound.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 0.6f);
            }
        }.runTaskTimer(plugin, 0L, 2L);
        running.add(task);
        running.removeIf(BukkitTask::isCancelled);
    }

    private boolean isEnemy(LivingEntity e, Player owner, boolean hitPlayers) {
        if (e.equals(owner) || e instanceof ArmorStand || e.isDead()) return false;
        if (e instanceof Tameable tm && owner.equals(tm.getOwner())) return false;
        if (e instanceof Player other) {
            if (!hitPlayers) return false;
            GameMode gm = other.getGameMode();
            return gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE;
        }
        return true;
    }

    public void cancelAll() {
        for (BukkitTask t : running) t.cancel();
        running.clear();
    }
}
