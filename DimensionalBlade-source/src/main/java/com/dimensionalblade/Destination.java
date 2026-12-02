package com.dimensionalblade;

public record Destination(Dim dim, double x, double y, double z) {
    public String pretty() {
        return String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f (%s)", x, y, z, dim.display());
    }
}
