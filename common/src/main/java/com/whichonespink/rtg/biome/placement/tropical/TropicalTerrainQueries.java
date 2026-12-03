package com.whichonespink.rtg.biome.placement.tropical;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Builds the regional climate, slope and species inputs used by tropical placement. Nodes average temperature
 * and humidity at the centre and four points 128 blocks away. Slope is the mean absolute height difference
 * from those four surrounding points to the centre, divided by their distance.
 *
 * <p>Contexts interpolate nodes on a 128-block grid. The species input comes from a shifted sample of the
 * seeded woodland field in RiverRouting. These are regional estimates, separate from the local climate reads
 * requested by tropical expansion conditions, and they don't inspect generated blocks.
 *
 * <p>The caller owns the node cache and must clear it when the sampler changes because keys contain only
 * horizontal block coordinates. TropicalPlacement supplies thread-local ownership and that reset. The whole
 * node map also clears when it reaches its size limit.
 */
final class TropicalTerrainQueries {

    private static final int GRID = 128;
    private static final int NODE_CACHE_LIMIT = 4096;

    static final class Cache {

        private final Map<Long, Context> nodes = new HashMap<>();

        void clear() {

            nodes.clear();
        }
    }

    record Context(double temperature, double humidity, double slope, double species) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                case SLOPE -> slope;
                case SPECIES -> species;
                default -> throw new IllegalArgumentException("Signal unavailable in tropical context: " + signal);
            };
        }

        Context mix(Context other, double fraction) {

            return new Context(lerp(temperature, other.temperature, fraction),
                lerp(humidity, other.humidity, fraction), lerp(slope, other.slope, fraction),
                lerp(species, other.species, fraction));
        }
    }

    private static double lerp(double start, double end, double fraction) {

        return start + (end - start) * fraction;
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

        double temperature = 0;
        double humidity = 0;
        double slope = 0;
        double centre = height(sampler, x, z);
        for (int[] offset : new int[][]{{0, 0}, {-128, 0}, {128, 0}, {0, -128}, {0, 128}}) {
            var point = new DensityFunction.SinglePointContext(x + offset[0], 128, z + offset[1]);
            temperature += sampler.temperature().compute(point);
            humidity += sampler.humidity().compute(point);
            slope += Math.abs(height(sampler, x + offset[0], z + offset[1]) - centre) / 128;
        }

        if (!(sampler.weirdness() instanceof RiverRouting routing) || routing.woodlands() == null) {
            throw new IllegalStateException("Missing seeded tropical selection field");
        }

        double species = routing.woodlands().species().compute(
            new DensityFunction.SinglePointContext(x + 81371, 128, z - 61987));
        var result = new Context(temperature / 5, humidity / 5, slope / 4, species);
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
            node(cache, sampler, gridX, gridZ + GRID).mix(node(cache, sampler, gridX + GRID, gridZ + GRID), blendX), blendZ);
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private TropicalTerrainQueries() {

    }
}
