package com.whichonespink.rtg.terrain;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Stores the OpenSimplex shape settings for each terrain family.
 *
 * <p>Each shape controls its blend strength, horizontal scale, vertical relief and octave count.
 * TerrainBuilder combines those settings with each family's baseline terrain. Family definitions also
 * supply stable noise salts and the labels and limits used by the editor.
 *
 * <p>Lowland settings occupy the four top-level numeric fields. Other families are stored by ID in the
 * profiles map, and a missing entry means that family's shape is disabled. The constructor copies the
 * map and validates its entries. The with methods return new settings rather than modifying this instance.
 *
 * <p>The aridRegions flag selects the shared arid-region layout independently of individual shape
 * strengths. Setting every shape's strength to zero doesn't clear that flag.
 */
public record SimplexTuning(double strength, double scale, double relief, int octaves, Map<String, Shape> profiles,
                            boolean aridRegions) {

    public SimplexTuning(double strength, double scale, double relief, int octaves, Map<String, Shape> profiles) {

        this(strength, scale, relief, octaves, profiles, false);
    }

    public SimplexTuning withAridRegions(boolean enabled) {

        return new SimplexTuning(strength, scale, relief, octaves, profiles, enabled);
    }

    /**
     * Terrain families with their editor defaults, relief limits and independent noise salts.
     *
     * <p>The IDs are used as profile-map keys. Changing a salt changes that family's noise pattern.
     */
    public enum Family {
        LOWLANDS("Gentle lowlands", 256, 18, 3, 40, 0x5254474c4f57L, "Broad shallow rises and hollows. Replaces Plains relief at full blend."),
        UPLANDS("Rolling uplands", 384, 38, 3, 90, 0x5254475501L, "Rounded hills centred around Y112 before transitions."),
        RUGGED("Rugged hills", 384, 42, 3, 100, 0x5254474802L, "Ridged hills rising from Y112, with broad shoulders."),
        MOUNTAINS("Mountain ranges", 768, 85, 3, 140, 0x5254474d03L, "Connected noise ridges above Mountain base height minus 20. Replaces Mountain relief at full blend."),
        PLATEAUS("Plateaus and mesas", 448, 18, 2, 60, 0x5254475004L, "Smoothly flattened high and low shelves starting at Y126."),
        ARID("Arid lowlands", 192, 12, 3, 40, 0x5254474405L, "Broad sandy undulations around Y77; not directional dune simulation."),
        WETLANDS("Wetlands", 160, 2, 2, 3, 0x5254475706L, "Shallow wet and dry hollows around Y61. Relief stays small."),
        RIVERS("River valleys", 256, 2, 2, 5, 0x5254475207L, "Varies channel beds and shoulders along the existing river corridors. Beds stay below sea level."),
        COASTS("Coastal margins", 320, 4, 2, 12, 0x5254474308L, "Adds gentle variation only inside the existing land/sea transition band."),
        SHELVES("Ocean shelves", 384, 4, 3, 10, 0x5254475309L, "Shallow seabed variation around Ocean shelf height, capped below sea level."),
        OCEANS("Deep ocean basins", 640, 10, 3, 24, 0x5254474f0aL, "Broad seabed relief around Ocean floor height, capped below sea level."),
        ISLANDS("Offshore islands", 256, 18, 3, 50, 0x525447490bL, "Rounded ridges rising from Y78 within existing island footprints.");
        public final String label, help;
        public final double scale, relief, maxRelief;
        public final int octaves;
        public final long salt;

        Family(String label, double scale, double relief, int octaves, double maxRelief, long salt, String help) {

            this.label = label;
            this.scale = scale;
            this.relief = relief;
            this.octaves = octaves;
            this.maxRelief = maxRelief;
            this.salt = salt;
            this.help = help;
        }

        public String id() {

            return name().toLowerCase(Locale.ROOT);
        }

        public Shape recommended() {

            return new Shape(1, scale, relief, octaves);
        }

        public Shape disabled() {

            return recommended().with(0, 0);
        }
    }

    /**
     * Validated shape controls for one family. Strength is a blend from zero to one, scale is
     * horizontal distance in blocks, and relief controls the vertical amplitude in blocks.
     *
     * <p>Construction checks the shared bounds. SimplexTuning also checks the family's relief limit
     * when the shape is added to its settings.
     */
    public record Shape(double strength, double scale, double relief, int octaves) {

        public Shape {

            if (!Double.isFinite(strength) || strength < 0 || strength > 1 || !Double.isFinite(scale) || scale < 16 || scale > 4096 || !Double.isFinite(relief) || relief < 0 || relief > 140 || octaves < 1 || octaves > 6) {
                throw new IllegalArgumentException("Invalid OpenSimplex shape settings");
            }
        }

        public double value(int optionIndex) {

            return switch (optionIndex) {
                case 0 -> strength;
                case 1 -> scale;
                case 2 -> relief;
                case 3 -> octaves;
                default -> throw new IllegalArgumentException();
            };
        }

        public Shape with(int optionIndex, double value) {

            return switch (optionIndex) {
                case 0 -> new Shape(value, scale, relief, octaves);
                case 1 -> new Shape(strength, value, relief, octaves);
                case 2 -> new Shape(strength, scale, value, octaves);
                case 3 -> new Shape(strength, scale, relief, (int) Math.round(value));
                default -> throw new IllegalArgumentException();
            };
        }
    }

    public SimplexTuning(double strength, double scale, double relief, int octaves) {

        this(strength, scale, relief, octaves, Map.of());
    }

    public SimplexTuning {

        new Shape(strength, scale, relief, octaves);
        if (relief > Family.LOWLANDS.maxRelief) {
            throw new IllegalArgumentException("Invalid lowland relief");
        }

        profiles = profiles == null ? Map.of() : Map.copyOf(profiles);
        for (var entry : profiles.entrySet()) {
            Family f = Family.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
            if (f == Family.LOWLANDS || entry.getValue().relief() > f.maxRelief) {
                throw new IllegalArgumentException("Invalid profile: " + entry.getKey());
            }
        }
    }

    public static SimplexTuning defaults() {

        return new SimplexTuning(0, 256, 18, 3);
    }

    public Shape shape(Family f) {

        return f == Family.LOWLANDS ? new Shape(strength, scale, relief, octaves) : profiles.getOrDefault(f.id(), f.disabled());
    }

    public SimplexTuning with(Family f, Shape value) {

        if (f == Family.LOWLANDS) {
            return new SimplexTuning(value.strength(), value.scale(), value.relief(), value.octaves(), profiles, aridRegions);
        }

        var copy = new TreeMap<>(profiles);
        copy.put(f.id(), value);
        return new SimplexTuning(strength, scale, relief, octaves, copy, aridRegions);
    }

    public SimplexTuning with(int index, double value) {

        return with(Family.LOWLANDS, shape(Family.LOWLANDS).with(index, value));
    }

    public static SimplexTuning recommended() {

        var result = defaults();
        for (var f : Family.values()) {
            result = result.with(f, f.recommended());
        }

        return result;
    }

    public SimplexTuning disabled() {

        var result = this;
        for (var f : Family.values()) {
            result = result.with(f, shape(f).with(0, 0));
        }

        return result;
    }

    public int enabledCount() {

        int count = 0;
        for (var f : Family.values()) {
            if (shape(f).strength() > 0) {
                count++;
            }
        }

        return count;
    }
}
