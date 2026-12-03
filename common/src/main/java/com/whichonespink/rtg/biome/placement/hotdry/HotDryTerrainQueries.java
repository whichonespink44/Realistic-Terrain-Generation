package com.whichonespink.rtg.biome.placement.hotdry;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Supplies regional landform inputs and a separate, finer slope estimate for hot and dry placement.
 * Regional nodes average climate, height, mesa influence, plateau influence and erosion over five points.
 * Their slope is the mean absolute height difference between the centre and four surrounding points,
 * divided by the 128-block probe distance.
 *
 * <p>Regional contexts interpolate on a 128-block grid. Desert slope instead uses the largest height difference
 * from four points 32 blocks away and interpolates on a 32-block grid. This finer measure catches steep faces
 * that the broader average can smooth out. Both use estimated terrain heights, not generated block surfaces.
 *
 * <p>The caller owns separate node and slope caches. Their keys contain only horizontal block coordinates,
 * so both must be cleared when the sampler changes. HotDryPlacement supplies thread-local ownership and that
 * reset. Each map also clears independently when it reaches its own size limit.
 */
final class HotDryTerrainQueries {

    private static final int REGIONAL_GRID = 128;
    private static final int SLOPE_GRID = 32;
    private static final int NODE_CACHE_LIMIT = 4096;
    private static final int SLOPE_CACHE_LIMIT = 8192;

    static final class Cache {

        private final Map<Long, Context> nodes = new HashMap<>();
        private final Map<Long, Double> slopes = new HashMap<>();

        void clear() {

            nodes.clear();
            slopes.clear();
        }
    }

    record Context(double temperature, double humidity, double height, double slope, double mesa,
                   double plateau, double erosion) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                case REGIONAL_HEIGHT -> height;
                case SLOPE -> slope;
                case MESA_INFLUENCE -> mesa;
                case PLATEAU_INFLUENCE -> plateau;
                case EROSION -> erosion;
                default -> throw new IllegalArgumentException("Signal unavailable in hot/dry context: " + signal);
            };
        }

        Context mix(Context other, double fraction) {

            return new Context(lerp(temperature, other.temperature, fraction),
                lerp(humidity, other.humidity, fraction),
                lerp(height, other.height, fraction), lerp(slope, other.slope, fraction),
                lerp(mesa, other.mesa, fraction), lerp(plateau, other.plateau, fraction),
                lerp(erosion, other.erosion, fraction));
        }
    }

    private static double lerp(double start, double other, double fraction) {

        return start + (other - start) * fraction;
    }

    private static double height(Climate.Sampler sampler, int x, int z) {

        return TerrainQueryCache.height(sampler, x, z);
    }

    static Context node(Cache cache, Climate.Sampler sampler, int x, int z) {

        long key = key(x, z);
        var saved = cache.nodes.get(key);
        if (saved != null) {
            return saved;
        }

        double centre = height(sampler, x, z);
        double temperature = 0;
        double humidity = 0;
        double regionalHeight = 0;
        double slope = 0;
        double mesa = 0;
        double plateau = 0;
        double erosion = 0;
        for (int[] offset : new int[][]{{0, 0}, {-REGIONAL_GRID, 0}, {REGIONAL_GRID, 0},
            {0, -REGIONAL_GRID}, {0, REGIONAL_GRID}}) {
            var signals = TerrainSignals.sample(sampler, x + offset[0], z + offset[1]);
            double ground = height(sampler, x + offset[0], z + offset[1]);
            temperature += signals.t();
            humidity += signals.h();
            regionalHeight += ground;
            erosion += signals.e();
            mesa += TerrainMasks.aridMesa(signals);
            plateau += TerrainMasks.mask("plateaus", signals);
            slope += Math.abs(ground - centre) / REGIONAL_GRID;
        }

        var result = new Context(temperature / 5, humidity / 5, regionalHeight / 5, slope / 4,
            mesa / 5, plateau / 5, erosion / 5);
        if (cache.nodes.size() >= NODE_CACHE_LIMIT) {
            cache.nodes.clear();
        }

        cache.nodes.put(key, result);
        return result;
    }

    static Context context(Cache cache, Climate.Sampler sampler, int x, int z) {

        int gridX = Math.floorDiv(x, REGIONAL_GRID) * REGIONAL_GRID;
        int gridZ = Math.floorDiv(z, REGIONAL_GRID) * REGIONAL_GRID;
        double blendX = ProfileSignals.smooth(0, REGIONAL_GRID, x - gridX);
        double blendZ = ProfileSignals.smooth(0, REGIONAL_GRID, z - gridZ);
        return node(cache, sampler, gridX, gridZ)
            .mix(node(cache, sampler, gridX + REGIONAL_GRID, gridZ), blendX)
            .mix(node(cache, sampler, gridX, gridZ + REGIONAL_GRID)
                .mix(node(cache, sampler, gridX + REGIONAL_GRID, gridZ + REGIONAL_GRID), blendX), blendZ);
    }

    private static double slopeNode(Cache cache, Climate.Sampler sampler, int x, int z) {

        long key = key(x, z);
        var saved = cache.slopes.get(key);
        if (saved != null) {
            return saved;
        }

        double centre = height(sampler, x, z);
        double slope = 0;
        for (int[] offset : new int[][]{{-SLOPE_GRID, 0}, {SLOPE_GRID, 0}, {0, -SLOPE_GRID}, {0, SLOPE_GRID}}) {
            slope = Math.max(slope, Math.abs(height(sampler, x + offset[0], z + offset[1]) - centre) / SLOPE_GRID);
        }

        if (cache.slopes.size() >= SLOPE_CACHE_LIMIT) {
            cache.slopes.clear();
        }

        cache.slopes.put(key, slope);
        return slope;
    }

    /**
     * Smoothed neighbourhood steepness, independent of individual block steps.
     */
    static double desertSlope(Cache cache, Climate.Sampler sampler, int x, int z) {

        int gridX = Math.floorDiv(x, SLOPE_GRID) * SLOPE_GRID;
        int gridZ = Math.floorDiv(z, SLOPE_GRID) * SLOPE_GRID;
        double blendX = ProfileSignals.smooth(0, SLOPE_GRID, x - gridX);
        double blendZ = ProfileSignals.smooth(0, SLOPE_GRID, z - gridZ);
        return lerp(lerp(slopeNode(cache, sampler, gridX, gridZ),
                slopeNode(cache, sampler, gridX + SLOPE_GRID, gridZ), blendX),
            lerp(slopeNode(cache, sampler, gridX, gridZ + SLOPE_GRID),
                slopeNode(cache, sampler, gridX + SLOPE_GRID, gridZ + SLOPE_GRID), blendX), blendZ);
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private HotDryTerrainQueries() {

    }
}
