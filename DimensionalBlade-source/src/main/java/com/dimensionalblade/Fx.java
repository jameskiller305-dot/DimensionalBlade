package com.dimensionalblade;

import org.bukkit.Color;
import org.bukkit.Particle;

/** Shared particle colours. */
final class Fx {
    private Fx() {}

    static final Particle.DustOptions VIOLET = new Particle.DustOptions(Color.fromRGB(150, 0, 255), 1.3f);
    static final Particle.DustOptions BRIGHT = new Particle.DustOptions(Color.fromRGB(215, 150, 255), 1.1f);
    static final Particle.DustOptions BLACK = new Particle.DustOptions(Color.fromRGB(2, 0, 4), 2.2f);
    static final Particle.DustOptions WHITE = new Particle.DustOptions(Color.fromRGB(255, 255, 255), 1.5f);

    static Particle.DustOptions tint(Dim dim) {
        return new Particle.DustOptions(dim.tint(), 1.0f);
    }
}
