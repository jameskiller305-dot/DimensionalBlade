package com.dimensionalblade;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player destination, saved destinations and rift charges. */
public final class DataStore {
    private final DimensionalBladePlugin plugin;
    private final File file;
    private YamlConfiguration yml = new YamlConfiguration();

    public DataStore(DimensionalBladePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "playerdata.yml");
    }

    public void load() {
        plugin.getDataFolder().mkdirs();
        yml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    public void save() {
        try {
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save playerdata.yml: " + e.getMessage());
        }
    }

    private String base(UUID id) { return "players." + id; }

    public Dim getDim(UUID id) {
        try {
            return Dim.valueOf(yml.getString(base(id) + ".dim", "OVERWORLD"));
        } catch (IllegalArgumentException e) {
            return Dim.OVERWORLD;
        }
    }

    public void setDim(UUID id, Dim dim) {
        yml.set(base(id) + ".dim", dim.name());
        save();
    }

    public boolean hasCoords(UUID id) { return yml.getBoolean(base(id) + ".set", false); }

    public void setCoords(UUID id, double x, double y, double z) {
        yml.set(base(id) + ".x", x);
        yml.set(base(id) + ".y", y);
        yml.set(base(id) + ".z", z);
        yml.set(base(id) + ".set", true);
        save();
    }

    /** Current destination (coords + dimension) or null if coordinates were never set. */
    public Destination getCurrent(UUID id) {
        if (!hasCoords(id)) return null;
        return new Destination(getDim(id),
                yml.getDouble(base(id) + ".x"),
                yml.getDouble(base(id) + ".y"),
                yml.getDouble(base(id) + ".z"));
    }

    public void load(UUID id, Destination d) {
        yml.set(base(id) + ".dim", d.dim().name());
        setCoords(id, d.x(), d.y(), d.z());
    }

    public Map<String, Destination> getSaved(UUID id) {
        Map<String, Destination> out = new LinkedHashMap<>();
        ConfigurationSection sec = yml.getConfigurationSection(base(id) + ".saved");
        if (sec == null) return out;
        for (String name : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(name);
            if (s == null) continue;
            Dim dim;
            try {
                dim = Dim.valueOf(s.getString("dim", "OVERWORLD"));
            } catch (IllegalArgumentException e) {
                dim = Dim.OVERWORLD;
            }
            out.put(name, new Destination(dim, s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
        }
        return out;
    }

    public void putSaved(UUID id, String name, Destination d) {
        String p = base(id) + ".saved." + name;
        yml.set(p + ".dim", d.dim().name());
        yml.set(p + ".x", d.x());
        yml.set(p + ".y", d.y());
        yml.set(p + ".z", d.z());
        save();
    }

    public void removeSaved(UUID id, String name) {
        yml.set(base(id) + ".saved." + name, null);
        save();
    }

    public int getCharges(UUID id) { return yml.getInt(base(id) + ".uses", 0); }

    public void addCharges(UUID id, int delta) {
        yml.set(base(id) + ".uses", Math.max(0, getCharges(id) + delta));
        save();
    }
}
