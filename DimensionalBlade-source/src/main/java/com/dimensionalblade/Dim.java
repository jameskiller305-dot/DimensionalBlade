package com.dimensionalblade;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.World;

public enum Dim {
    OVERWORLD("Overworld", World.Environment.NORMAL, Material.GRASS_BLOCK, Color.fromRGB(90, 200, 120)),
    NETHER("Nether", World.Environment.NETHER, Material.NETHERRACK, Color.fromRGB(210, 50, 20)),
    END("The End", World.Environment.THE_END, Material.END_STONE, Color.fromRGB(190, 150, 230));

    private final String display;
    private final World.Environment env;
    private final Material icon;
    private final Color tint;

    Dim(String display, World.Environment env, Material icon, Color tint) {
        this.display = display;
        this.env = env;
        this.icon = icon;
        this.tint = tint;
    }

    public String display() { return display; }
    public Material icon() { return icon; }
    public Color tint() { return tint; }

    /** First loaded world of this dimension type, or null. */
    public World world() {
        for (World w : Bukkit.getWorlds()) {
            if (w.getEnvironment() == env) return w;
        }
        return null;
    }

    public static Dim of(World w) {
        return switch (w.getEnvironment()) {
            case NETHER -> NETHER;
            case THE_END -> END;
            default -> OVERWORLD;
        };
    }
}
