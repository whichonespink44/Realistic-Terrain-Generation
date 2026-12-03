package com.whichonespink.rtg.biome.placement.woodland;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.helper.ClimateBoundary;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Builds the regional inputs used by woodland host rules and enclaves. Grid nodes combine averaged climate,
 * seeded woodland fields and broad terrain-height probes. Contexts interpolate those nodes on a 128-block grid,
 * then apply the shared cool-boundary temperature adjustment at the requested block position.
 *
 * <p>Slope and regional height come from four surrounding height estimates. Water fraction counts how many
 * of those estimates fall below sea level, so it isn't a measurement of water blocks in generated chunks.
 * A regional competition key is added only when the host catalogue needs one.
 *
 * <p>The caller owns the node cache and must clear it when its sampler or sea level changes. Keys contain
 * only horizontal coordinates, and the whole node map clears at its size limit. WoodlandPlacement provides
 * the thread-local ownership and sampler reset. Sampling requires seeded woodland fields in RiverRouting.
 */
final class WoodlandTerrainQueries {

    private static final int GRID = 128;
    private static final int NODE_CACHE_LIMIT = 4096;

    static final class Cache {

        private final Map<Long, Context> nodes = new HashMap<>();

        void clear() {

            nodes.clear();
        }
    }

    /**
     * Sampled rule inputs. Node and interpolated contexts have no competition key until one is assigned.
     */
    record Context(double temperature, double humidity, double openness, double species, double maturity,
                   double slope, double regionalHeight, double waterFraction,
                   long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                case OPENNESS -> openness;
                case REGIONAL_HEIGHT -> regionalHeight;
                case WATER_FRACTION -> waterFraction;
                case SPECIES -> species;
                case MATURITY -> maturity;
                case SLOPE -> slope;
                default -> throw new IllegalArgumentException("Signal unavailable in woodland context: " + signal);
            };
        }

        Context mix(Context b, double t) {

            return new Context(lerp(temperature, b.temperature, t), lerp(humidity, b.humidity, t),
                lerp(openness, b.openness, t), lerp(species, b.species, t), lerp(maturity, b.maturity, t),
                lerp(slope, b.slope, t), lerp(regionalHeight, b.regionalHeight, t),
                lerp(waterFraction, b.waterFraction, t), 0);
        }
    }

    private static double lerp(double a, double b, double t) {

        return a + (b - a) * t;
    }

    private static double height(Climate.Sampler sampler, int x, int z) {

        return TerrainQueryCache.height(sampler, x, z);
    }

    static double noise(DensityFunction densityFunction, int x, int z) {

        return densityFunction.compute(new DensityFunction.SinglePointContext(x, 128, z));
    }

    static Context node(Cache cache, Climate.Sampler sampler, int x, int z, double seaLevel) {

        long key = key(x, z);
        var old = cache.nodes.get(key);
        if (old != null) {
            return old;
        }

        double temperature = 0;
        double humidity = 0;
        for (int[] offset : new int[][]{{0, 0}, {-96, 0}, {96, 0}, {0, -96}, {0, 96}}) {
            temperature += noise(sampler.temperature(), x + offset[0], z + offset[1]);
            humidity += noise(sampler.humidity(), x + offset[0], z + offset[1]);
        }

        // Independent woodland fields vary hosts without shifting the climate zones.
        if (!(sampler.weirdness() instanceof RiverRouting routing)
            || routing.woodlands() == null) {
            throw new IllegalStateException("Woodland fields must be seeded with the climate sampler");
        }

        var fields = routing.woodlands();
        double openness = noise(fields.openness(), x + 17011, z - 9317);
        double species = noise(fields.species(), x - 23003, z + 15101);
        double maturity = noise(fields.maturity(), x + 37019, z + 27011);

        // Measure broad gradients, not single-block steps or absolute altitude.
        double east = height(sampler, x + 64, z);
        double west = height(sampler, x - 64, z);
        double south = height(sampler, x, z + 64);
        double north = height(sampler, x, z - 64);
        double slope = Math.hypot(east - west, south - north) / 128;
        double meanHeight = (east + west + south + north) / 4;
        double waterFraction = ((east < seaLevel ? 1 : 0) + (west < seaLevel ? 1 : 0)
            + (south < seaLevel ? 1 : 0) + (north < seaLevel ? 1 : 0)) / 4.0;
        var result = new Context(temperature / 5, humidity / 5, openness, species, maturity, slope, meanHeight,
            waterFraction, 0);
        if (cache.nodes.size() >= NODE_CACHE_LIMIT) {
            cache.nodes.clear();
        }

        cache.nodes.put(key, result);
        return result;
    }

    static Context context(Cache cache, Climate.Sampler sampler, int x, int z, double seaLevel, boolean competition) {

        int gx = Math.floorDiv(x, GRID) * GRID;
        int gz = Math.floorDiv(z, GRID) * GRID;
        double tx = ProfileSignals.smooth(0, GRID, x - gx);
        double tz = ProfileSignals.smooth(0, GRID, z - gz);
        var result = node(cache, sampler, gx, gz, seaLevel).mix(node(cache, sampler, gx + GRID, gz, seaLevel), tx).mix(
            node(cache, sampler, gx, gz + GRID, seaLevel).mix(node(cache, sampler, gx + GRID, gz + GRID, seaLevel), tx), tz);
        result = new Context(ClimateBoundary.temperature(sampler, x, z, result.temperature), result.humidity,
            result.openness, result.species, result.maturity, result.slope, result.regionalHeight,
            result.waterFraction, 0);
        if (!competition) {
            return result;
        }

        var fields = ((RiverRouting) sampler.weirdness()).woodlands();
        long region = RegionalChoice.key(fields.species().seed(), x, z,
            result.species, result.maturity);
        return new Context(result.temperature, result.humidity, result.openness, result.species, result.maturity,
            result.slope, result.regionalHeight, result.waterFraction, region);
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private WoodlandTerrainQueries() {

    }
}
