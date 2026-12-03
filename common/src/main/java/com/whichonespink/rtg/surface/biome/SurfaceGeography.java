package com.whichonespink.rtg.surface.biome;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Exposes the natural geography needed by surface painters, independently of a forced surface biome.
 * RtgBiomeSource supplies these queries without requiring painters to depend on editor classes.
 *
 * <p>Horizontal inputs are block coordinates. Only naturalSurfaceBiome() has a declared cell size for exact
 * reuse. Lake-shore strength and rocky-coast queries remain specific to their requested position.
 * Implementations without those optional features use the neutral defaults.
 */
public interface SurfaceGeography {

    String naturalSurfaceBiome(int x, int z, Climate.Sampler sampler);

    boolean forcedSurfaceBiome();

    default double coastalSurfaceHeight(int x, int z, Climate.Sampler sampler) {

        return TerrainQueryCache.height(sampler, x, z);
    }

    default boolean connectedShore(int x, int z, Climate.Sampler sampler) {

        return false;
    }


    /**
     * Exact horizontal cell size for naturalSurfaceBiome only. Other geography stays block-specific.
     */
    default int naturalSurfaceBiomeCellSize() {

        return 1;
    }

    /**
     * Independent lake shore character. Zero leaves ordinary river banks unchanged.
     */
    default double lakeShoreStrength(int x, int z, Climate.Sampler sampler) {

        return 0;
    }

    /**
     * Shared coastal character, independent of ocean temperature.
     */
    default boolean rockyCoast(int x, int z, Climate.Sampler sampler) {

        return false;
    }
}
