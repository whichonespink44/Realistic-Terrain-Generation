package com.whichonespink.rtg.config;

import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;

import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Resolves the startup snapshot from the generator that owns this generation call.
 */
public final class WorldGenerationPolicies {

    private static final GenerationPolicies OUTSIDE_RTG = GenerationPolicies.directorsCut();

    private WorldGenerationPolicies() {

    }

    public static GenerationPolicies get(ChunkGenerator generator) {

        if (generator.getBiomeSource() instanceof RtgBiomeSource source) {
            return source.generationPolicies();
        }

        return OUTSIDE_RTG;
    }

    public static GenerationPolicies get(WorldGenLevel level) {

        return get(level.getLevel().getChunkSource().getGenerator());
    }
}
