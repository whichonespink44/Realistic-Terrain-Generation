package com.whichonespink.rtg.generation.settings;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.level.WorldGenLevel;

import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Stores the per-world switch and shared underground river surface and lighting choices.
 * Missing fields retain the accepted defaults. Roof geometry remains fixed.
 */
public record UndergroundRiverSettings(Boolean enabled, List<String> palette, Double vineAbundance,
                                       Integer minimumVineLength, Integer maximumVineLength, Integer lichenBudget) {

    public UndergroundRiverSettings {

        if (enabled == null) {
            enabled = true;
        }

        if (palette == null) {
            palette = List.of("minecraft:stone", "minecraft:andesite", "minecraft:tuff");
        }

        palette = List.copyOf(palette);
        if (palette.size() != 3) {
            throw new IllegalArgumentException("Underground river palette needs three blocks");
        }

        for (String block : palette) {
            if (block.isBlank()) {
                throw new IllegalArgumentException("Empty underground river palette block");
            }
        }

        if (vineAbundance == null) {
            vineAbundance = .75;
        }

        if (minimumVineLength == null) {
            minimumVineLength = 3;
        }

        if (maximumVineLength == null) {
            maximumVineLength = 8;
        }

        if (lichenBudget == null) {
            lichenBudget = 24;
        }

        if (!Double.isFinite(vineAbundance) || vineAbundance < 0 || vineAbundance > 1
            || minimumVineLength < 2 || maximumVineLength > 12 || minimumVineLength > maximumVineLength
            || lichenBudget < 0 || lichenBudget > 64) {
            throw new IllegalArgumentException("Invalid underground river lighting settings");
        }
    }

    public static UndergroundRiverSettings defaults() {

        return new UndergroundRiverSettings(null, null, null, null, null, null);
    }

    public static UndergroundRiverSettings applied(WorldGenLevel world) {

        var generator = world.getLevel().getChunkSource().getGenerator();
        if (generator.getBiomeSource() instanceof RtgBiomeSource source && source.authoring() != null) {
            return source.authoring().world().undergroundRivers();
        }

        return defaults();
    }

    public UndergroundRiverSettings withEnabled(boolean value) {

        return new UndergroundRiverSettings(value, palette, vineAbundance, minimumVineLength, maximumVineLength, lichenBudget);
    }

    public UndergroundRiverSettings withBlock(int index, String block) {

        var blocks = new ArrayList<>(palette);
        blocks.set(index, block);
        return new UndergroundRiverSettings(enabled, blocks, vineAbundance, minimumVineLength, maximumVineLength, lichenBudget);
    }

    public UndergroundRiverSettings withLighting(double abundance, int minimum, int maximum, int budget) {

        return new UndergroundRiverSettings(enabled, palette, abundance, minimum, maximum, budget);
    }
}
