package com.whichonespink.rtg.generation;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Identifies river biome candidates in the carved passage without accessing chunks.
 * Near-water ownership continues through mouths. Nominal cover protects higher surface biomes.
 * Callers placing blocks must also verify actual water and ground.
 */
public final class RiverPassageQueries {

    private RiverPassageQueries() {

    }

    public static boolean freshwater(Climate.Sampler sampler, int x, int y, int z, double sea) {

        var routing = RiverRouting.find(sampler.weirdness());
        if (y <= sea - 8 || y >= sea + RiverPassageDensity.MAXIMUM_CLEARANCE
            || routing == null || routing.passage().minValue() >= 0) {
            return false;
        }

        // Biome zoom can select the neighbouring quart sample across a narrow water edge.
        if (y >= sea - 3 && y <= sea + 5) {
            int waterY = (int) sea;
            return inside(routing, x, waterY, z) || inside(routing, x - 4, waterY, z)
                || inside(routing, x + 4, waterY, z) || inside(routing, x, waterY, z - 4)
                || inside(routing, x, waterY, z + 4);
        }

        var point = new DensityFunction.SinglePointContext(x, y, z);
        boolean inside = routing.passage().compute(point) < 0;
        if (!inside && y < sea) {
            inside = routing.passageWater().compute(point) < 0;
        }

        if (!inside) {
            return false;
        }

        // Deeper bed samples retain the exact carved footprint without requiring a mountain above.
        if (y <= sea + 5) {
            return true;
        }

        // Keep a quart-cell margin between the bounded passage and the nominal mountain surface.
        return TerrainQueryCache.height(sampler, x, z) > sea + RiverPassageDensity.MAXIMUM_CLEARANCE + 4;
    }

    private static boolean inside(RiverRouting routing, int x, int y, int z) {

        return routing.passage().compute(new DensityFunction.SinglePointContext(x, y, z)) < 0;
    }
}
