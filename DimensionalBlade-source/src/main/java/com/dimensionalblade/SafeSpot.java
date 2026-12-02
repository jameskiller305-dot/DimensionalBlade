package com.dimensionalblade;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.EnumSet;
import java.util.Set;

/** Finds a standable, non-hazardous spot at/near the requested coordinates. */
final class SafeSpot {
    private SafeSpot() {}

    private static final Set<Material> HAZARDS = EnumSet.of(
            Material.LAVA, Material.FIRE, Material.SOUL_FIRE, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.MAGMA_BLOCK, Material.CACTUS, Material.SWEET_BERRY_BUSH, Material.WITHER_ROSE,
            Material.POWDER_SNOW, Material.COBWEB, Material.POINTED_DRIPSTONE, Material.CAULDRON);

    /** Searches up to 6 blocks above/below the requested Y. Returns null if nothing safe was found. */
    static Location find(World w, double x, double y, double z) {
        if (!w.getWorldBorder().isInside(new Location(w, x, y, z))) return null;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y);
        int min = w.getMinHeight() + 1;
        int max = w.getMaxHeight() - 2;
        if (w.getEnvironment() == World.Environment.NETHER) max = Math.min(max, 125); // never the bedrock roof

        for (int off = 0; off <= 6; off++) {
            for (int sign : (off == 0 ? new int[]{1} : new int[]{1, -1})) {
                int yy = by + off * sign;
                if (yy < min || yy > max) continue;
                if (isSafe(w, bx, yy, bz)) return new Location(w, bx + 0.5, yy, bz + 0.5);
            }
        }
        return null;
    }

    private static boolean isSafe(World w, int x, int y, int z) {
        Block feet = w.getBlockAt(x, y, z);
        Block head = w.getBlockAt(x, y + 1, z);
        Block floor = w.getBlockAt(x, y - 1, z);
        if (!feet.isPassable() || feet.isLiquid() || HAZARDS.contains(feet.getType())) return false;
        if (!head.isPassable() || head.isLiquid() || HAZARDS.contains(head.getType())) return false;
        return floor.getType().isSolid() && !HAZARDS.contains(floor.getType());
    }
}
