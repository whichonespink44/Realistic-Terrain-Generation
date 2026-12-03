package com.whichonespink.rtg.biome.placement.wetland;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.helper.ClimateBoundary;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Supplies the regional terrain inputs used by wetland suitability and variant selection. Each grid node
 * averages climate, height and wetland influence at its centre and four surrounding points. Its slope is the
 * largest sampled height difference from the centre, divided by the probe distance.
 *
 * <p>Contexts interpolate nodes on a 64-block grid and apply the shared cool-boundary temperature adjustment.
 * Water fraction counts height estimates below Y64, not actual water blocks or a configurable sea level.
 * These regional values are distinct from the local height and climate checks in WetlandPlacement.
 *
 * <p>The caller owns the node cache. Keys contain only horizontal block coordinates, so changing the sampler
 * requires a clear. WetlandPlacement provides thread-local ownership and that reset. The node map also clears
 * as a whole when it reaches its size limit.
 */
final class WetlandTerrainQueries {

    private static final int GRID = 64;
    private static final int NODE_CACHE_LIMIT = 4096;

    static final class Cache {

        private final Map<Long, Context> nodes = new HashMap<>();

        void clear() {

            nodes.clear();
        }
    }

    record Context(double temperature, double humidity, double height, double slope, double wet,
                   double water) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                case REGIONAL_HEIGHT -> height;
                case SLOPE -> slope;
                case WETLAND_INFLUENCE -> wet;
                case WATER_FRACTION -> water;
                default ->
                    throw new IllegalArgumentException("Signal unavailable in wetland regional context: " + signal);
            };
        }

        Context mix(Context b, double f) {

            return new Context(lerp(temperature, b.temperature, f), lerp(humidity, b.humidity, f),
                lerp(height, b.height, f), lerp(slope, b.slope, f), lerp(wet, b.wet, f), lerp(water, b.water, f));
        }
    }

    private static double lerp(double a, double b, double f) {

        return a + (b - a) * f;
    }

    static double height(Climate.Sampler sampler, int x, int z) {

        return TerrainQueryCache.height(sampler, x, z);
    }

    static Context node(Cache cache, Climate.Sampler sampler, int x, int z) {

        long k = key(x, z);
        var saved = cache.nodes.get(k);
        if (saved != null) {
            return saved;
        }

        double temperature = 0;
        double humidity = 0;
        double heightTotal = 0;
        double slope = 0;
        double wet = 0;
        double water = 0;
        double centre = height(sampler, x, z);
        for (int[] offset : new int[][]{{0, 0}, {-64, 0}, {64, 0}, {0, -64}, {0, 64}}) {
            int xx = x + offset[0];
            int zz = z + offset[1];
            var signals = TerrainSignals.sample(sampler, xx, zz);
            double yy = height(sampler, xx, zz);
            temperature += signals.t();
            humidity += signals.h();
            heightTotal += yy;
            wet += TerrainMasks.mask("wetlands", signals);
            if (yy < 64) {
                water++;
            }

            slope = Math.max(slope, Math.abs(yy - centre) / 64);
        }

        var result = new Context(temperature / 5, humidity / 5, heightTotal / 5, slope, wet / 5, water / 5);
        if (cache.nodes.size() >= NODE_CACHE_LIMIT) {
            cache.nodes.clear();
        }

        cache.nodes.put(k, result);
        return result;
    }

    static Context context(Cache cache, Climate.Sampler sampler, int x, int z) {

        int gx = Math.floorDiv(x, GRID) * GRID;
        int gz = Math.floorDiv(z, GRID) * GRID;
        double tx = ProfileSignals.smooth(0, GRID, x - gx);
        double tz = ProfileSignals.smooth(0, GRID, z - gz);
        var c = node(cache, sampler, gx, gz).mix(node(cache, sampler, gx + GRID, gz), tx).mix(
            node(cache, sampler, gx, gz + GRID).mix(node(cache, sampler, gx + GRID, gz + GRID), tx), tz);
        return new Context(ClimateBoundary.temperature(sampler, x, z, c.temperature), c.humidity, c.height, c.slope, c.wet,
            c.water);
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private WetlandTerrainQueries() {

    }
}
