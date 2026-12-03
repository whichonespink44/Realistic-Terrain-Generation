package com.whichonespink.rtg.decoration.feature.shrub;

import java.util.List;

import net.minecraft.resources.Identifier;

/**
 * Stores whole-shrub height and diameter ranges, spacing and weighted material pairs.
 * Dimensions include the foliage. Shrubs uses spacing as an extra clearance margin around the chosen
 * footprint and selects a wood/leaf pair by relative weight.
 *
 * <p>Construction validates ranges and identifier syntax and copies the palette list. Actual log and
 * leaf tags are checked during placement. An empty list or all-zero weights produces no shrub.
 *
 * <p>Editing methods return new settings. Changing one dimension bound also adjusts its partner when
 * needed to keep the range ordered.
 */
public record ShrubSettings(int minHeight, int maxHeight, int minDiameter, int maxDiameter,
                            int spacing, List<Palette> variants) {

    public record Palette(String wood, String leaves, int weight) {

        public Palette {

            Identifier.parse(wood);
            Identifier.parse(leaves);
            if (weight < 0 || weight > 100) {
                throw new IllegalArgumentException("Invalid shrub weight");
            }
        }
    }

    public ShrubSettings {

        if (minHeight < 1 || maxHeight < minHeight || maxHeight > 4 || minDiameter < 3
            || maxDiameter < minDiameter || maxDiameter > 7 || spacing < 0 || spacing > 4) {
            throw new IllegalArgumentException("Invalid shrub dimensions");
        }

        variants = variants == null ? List.of() : List.copyOf(variants);
        if (variants.size() > 64) {
            throw new IllegalArgumentException("Too many shrub variants");
        }
    }

    public static ShrubSettings defaults() {

        return new ShrubSettings(1, 2, 3, 5, 1, List.of(
            new Palette("minecraft:oak_log", "minecraft:oak_leaves", 50),
            new Palette("minecraft:birch_log", "minecraft:birch_leaves", 50)));
    }

    public ShrubSettings variants(List<Palette> values) {

        return new ShrubSettings(minHeight, maxHeight, minDiameter, maxDiameter, spacing, values);
    }

    public ShrubSettings minHeight(int value) {

        return new ShrubSettings(value, Math.max(value, maxHeight), minDiameter, maxDiameter, spacing, variants);
    }

    public ShrubSettings maxHeight(int value) {

        return new ShrubSettings(Math.min(minHeight, value), value, minDiameter, maxDiameter, spacing, variants);
    }

    public ShrubSettings minDiameter(int value) {

        return new ShrubSettings(minHeight, maxHeight, value, Math.max(value, maxDiameter), spacing, variants);
    }

    public ShrubSettings maxDiameter(int value) {

        return new ShrubSettings(minHeight, maxHeight, Math.min(minDiameter, value), value, spacing, variants);
    }

    public ShrubSettings spacing(int value) {

        return new ShrubSettings(minHeight, maxHeight, minDiameter, maxDiameter, value, variants);
    }

}
