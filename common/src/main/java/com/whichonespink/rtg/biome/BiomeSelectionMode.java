package com.whichonespink.rtg.biome;

import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Identifies the biome-selection path from the erosion function named by the generator settings.
 *
 * <p>The recognised resource keys distinguish profile selection, complete terrain and complete terrain
 * with arid regions. A function without a registry key, or a key that isn't recognised, selects fallback
 * behaviour. The choice comes from the function's identity, not its sampled erosion value.
 *
 * <p>RtgBiomeSource uses this result to choose its placement path. These marker keys must agree with
 * the router produced by TerrainSettingsBuilder. Callers must wait until the generator settings are
 * available before inspecting their router.
 */
enum BiomeSelectionMode {

    FALLBACK, PROFILES, COMPLETE, COMPLETE_ARID;

    static BiomeSelectionMode from(NoiseGeneratorSettings settings) {

        if (settings.noiseRouter().erosion() instanceof DensityFunctions.HolderHolder marker) {
            var key = marker.function().unwrapKey();
            if (key.isPresent()) {
                String id = GenerationIdentity.canonical(key.get().identifier().toString());
                return switch (id) {
                    case "rtg:terrain/experiment/profile_signal" -> PROFILES;
                    case "rtg:terrain/complete/region" -> COMPLETE;
                    case "rtg:terrain/complete/arid_region" -> COMPLETE_ARID;
                    default -> FALLBACK;
                };
            }
        }

        return FALLBACK;
    }

    boolean active() {

        return this != FALLBACK;
    }

    boolean complete() {

        return this == COMPLETE || this == COMPLETE_ARID;
    }

    boolean arid() {

        return this == COMPLETE_ARID;
    }
}
