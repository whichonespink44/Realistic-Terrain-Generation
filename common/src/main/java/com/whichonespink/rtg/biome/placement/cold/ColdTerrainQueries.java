package com.whichonespink.rtg.biome.placement.cold;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.InitialBiomeSelection;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.terrain.ProfileSignals;

/**
 * Builds the regional temperature, cold-support, slope and height inputs used by cold placement.
 * Each node averages nine temperature samples on a grid with 192-block spacing. Cold support is the fraction
 * passing InitialBiomeSelection's cold-region threshold, not a count of already selected snowy biomes.
 *
 * <p>Height is estimated directly from the sampler's depth field at Y128. Node slope is the largest absolute
 * height difference from four points 64 blocks away, divided by that distance. Contexts interpolate these
 * values on a 128-block grid without inspecting generated terrain or recursively selecting biomes.
 *
 * <p>The caller owns the node cache and must clear it when the sampler changes because keys contain only
 * horizontal block coordinates. ColdPlacement supplies thread-local ownership and that reset. The whole
 * node map also clears at its size limit.
 */
final class ColdTerrainQueries {

    private static final int GRID = 128;
    private static final int NODE_CACHE_LIMIT = 4096;
    private static final int TEMPERATURE_SPACING = 192;
    private static final int SLOPE_SPACING = 64;

    static final class Cache {

        private final Map<Long, Context> nodes = new HashMap<>();

        void clear() {

            nodes.clear();
        }
    }

    record Context(double temperature, double coldSupport, double slope,
                   double height) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case COLD_SUPPORT -> coldSupport;
                case SLOPE -> slope;
                case REGIONAL_HEIGHT -> height;
                default -> throw new IllegalArgumentException("Unavailable cold regional signal: " + signal);
            };
        }

        Context mix(Context other, double fraction) {

            return new Context(lerp(temperature, other.temperature, fraction),
                lerp(coldSupport, other.coldSupport, fraction),
                lerp(slope, other.slope, fraction), lerp(height, other.height, fraction));
        }
    }

    static double lerp(double start, double other, double fraction) {

        return start + (other - start) * fraction;
    }

    static double noise(DensityFunction densityFunction, int x, int z) {

        return densityFunction.compute(new DensityFunction.SinglePointContext(x, 128, z));
    }

    static double height(Climate.Sampler sampler, int x, int z) {

        return 128 + 128 * noise(sampler.depth(), x, z);
    }

    static Context node(Cache cache, Climate.Sampler sampler, int x, int z) {

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var old = cache.nodes.get(key);
        if (old != null) {
            return old;
        }

        double temperature = 0;
        double cold = 0;
        double slope = 0;
        double centre = height(sampler, x, z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int sampleX = x + dx * TEMPERATURE_SPACING;
                int sampleZ = z + dz * TEMPERATURE_SPACING;
                double localTemperature = noise(sampler.temperature(), sampleX, sampleZ);
                temperature += localTemperature;
                if (InitialBiomeSelection.coldRegion(localTemperature)) {
                    cold++;
                }
            }
        }

        for (int[] offset : new int[][]{{-SLOPE_SPACING, 0}, {SLOPE_SPACING, 0},
            {0, -SLOPE_SPACING}, {0, SLOPE_SPACING}}) {
            slope = Math.max(slope, Math.abs(height(sampler, x + offset[0], z + offset[1]) - centre) / SLOPE_SPACING);
        }

        var result = new Context(temperature / 9, cold / 9, slope, centre);
        if (cache.nodes.size() >= NODE_CACHE_LIMIT) {
            cache.nodes.clear();
        }

        cache.nodes.put(key, result);
        return result;
    }

    static Context context(Cache cache, Climate.Sampler sampler, int x, int z) {

        int gridX = Math.floorDiv(x, GRID) * GRID;
        int gridZ = Math.floorDiv(z, GRID) * GRID;
        double blendX = ProfileSignals.smooth(0, GRID, x - gridX);
        double blendZ = ProfileSignals.smooth(0, GRID, z - gridZ);
        return node(cache, sampler, gridX, gridZ).mix(node(cache, sampler, gridX + GRID, gridZ), blendX).mix(
            node(cache, sampler, gridX, gridZ + GRID)
                .mix(node(cache, sampler, gridX + GRID, gridZ + GRID), blendX), blendZ);
    }

    private ColdTerrainQueries() {

    }
}
