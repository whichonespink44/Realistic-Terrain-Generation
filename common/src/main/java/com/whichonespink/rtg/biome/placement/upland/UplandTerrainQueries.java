package com.whichonespink.rtg.biome.placement.upland;

import java.util.HashMap;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.ProfileSignals;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Samples the terrain measurements used to qualify uplands and connect mountain faces. Regional nodes combine
 * climate, mountain masks and five height estimates spanning 192 blocks from the centre. Exposure and species
 * reuse seeded woodland fields with separate offsets.
 *
 * <p>Regional relief is the sampled height range, and prominence is the highest sample above the mean. Mountain
 * footprint is the fraction of samples above the mask threshold. These are bounded local estimates, not an
 * analysis of an entire mountain range. Regional contexts interpolate on a 128-block grid.
 *
 * <p>Finer shape nodes use probes 64 blocks from the centre and interpolate on a 64-block grid. Shape height is
 * the five-point mean, slope is the largest difference from the centre divided by distance, and relief is the
 * sampled range. Heights come from the depth field rather than generated blocks.
 *
 * <p>The caller owns separate node and shape caches and must clear both when the sampler changes. UplandPlacement
 * provides that reset and thread-local ownership. Each map also clears independently at its size limit.
 */
public final class UplandTerrainQueries {

    private static final int GRID = 128;

    static final class Cache {

        private final HashMap<Long, Context> nodes = new HashMap<>();
        private final HashMap<Long, Shape> shapes = new HashMap<>();

        void clear() {

            nodes.clear();
            shapes.clear();
        }
    }

    public record Context(double height, double mountain, double slope, double temperature, double humidity,
                          double exposure, double species, double core, double footprint, double relief,
                          double prominence) {

        Context mix(Context b, double t) {

            return new Context(lerp(height, b.height, t), lerp(mountain, b.mountain, t),
                lerp(slope, b.slope, t), lerp(temperature, b.temperature, t), lerp(humidity, b.humidity, t),
                lerp(exposure, b.exposure, t), lerp(species, b.species, t),
                lerp(core, b.core, t), lerp(footprint, b.footprint, t), lerp(relief, b.relief, t),
                lerp(prominence, b.prominence, t));
        }
    }

    record Shape(double height, double slope, double relief) {

        Shape mix(Shape b, double t) {

            return new Shape(lerp(height, b.height, t), lerp(slope, b.slope, t), lerp(relief, b.relief, t));
        }
    }

    private static double lerp(double a, double b, double t) {

        return a + (b - a) * t;
    }

    private static double noise(DensityFunction densityFunction, int x, int z) {

        return densityFunction.compute(new DensityFunction.SinglePointContext(x, 128, z));
    }

    static Context node(Cache cache, Climate.Sampler s, int x, int z) {

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var old = cache.nodes.get(key);
        if (old != null) {
            return old;
        }

        double height = 0, mountain = 0, t = 0, h = 0, slope = 0, core = 0, footprint = 0;
        double minHeight = Double.POSITIVE_INFINITY, maxHeight = Double.NEGATIVE_INFINITY;
        double centre = 128 + 128 * noise(s.depth(), x, z);
        for (int[] d : new int[][]{{0, 0}, {-192, 0}, {192, 0}, {0, -192}, {0, 192}}) {
            int xx = x + d[0], zz = z + d[1];
            var signals = TerrainSignals.sample(s, xx, zz);
            double y = 128 + 128 * noise(s.depth(), xx, zz);
            double mask = TerrainMasks.mask("mountains", signals);
            height += y;
            mountain += mask;
            t += signals.t();
            h += signals.h();
            core += TerrainMasks.majorMountain(signals);
            footprint += mask > .35 ? 1 : 0;
            minHeight = Math.min(minHeight, y);
            maxHeight = Math.max(maxHeight, y);
            if (d[0] != 0 || d[1] != 0) {
                slope += Math.abs(y - centre) / 192;
            }
        }

        if (!(s.weirdness() instanceof RiverRouting routing) || routing.woodlands() == null) {
            throw new IllegalStateException("Upland selection requires seeded regional fields");
        }

        var fields = routing.woodlands();

        // Different offsets from woodland selection: shared seed-local fields, distinct regional choices.
        double exposure = noise(fields.openness(), x - 47921, z + 31991);
        double species = noise(fields.species(), x + 53117, z - 41011);
        var result = new Context(height / 5, mountain / 5, slope / 4, t / 5, h / 5, exposure, species, core / 5,
            footprint / 5, maxHeight - minHeight, maxHeight - height / 5);
        if (cache.nodes.size() >= 4096) {
            cache.nodes.clear();
        }

        cache.nodes.put(key, result);
        return result;
    }

    static Context context(Cache cache, Climate.Sampler s, int x, int z) {

        int gx = Math.floorDiv(x, GRID) * GRID, gz = Math.floorDiv(z, GRID) * GRID;
        double tx = ProfileSignals.smooth(0, GRID, x - gx), tz = ProfileSignals.smooth(0, GRID, z - gz);
        return node(cache, s, gx, gz).mix(node(cache, s, gx + GRID, gz), tx)
            .mix(node(cache, s, gx, gz + GRID).mix(node(cache, s, gx + GRID, gz + GRID), tx), tz);
    }

    static Shape shapeNode(Cache cache, Climate.Sampler s, int x, int z) {

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        var old = cache.shapes.get(key);
        if (old != null) {
            return old;
        }

        double centre = 128 + 128 * noise(s.depth(), x, z), sum = centre, min = centre, max = centre, slope = 0;
        for (int[] d : new int[][]{{-64, 0}, {64, 0}, {0, -64}, {0, 64}}) {
            double h = 128 + 128 * noise(s.depth(), x + d[0], z + d[1]);
            sum += h;
            min = Math.min(min, h);
            max = Math.max(max, h);
            slope = Math.max(slope, Math.abs(h - centre) / 64);
        }

        var result = new Shape(sum / 5, slope, max - min);
        if (cache.shapes.size() >= 4096) {
            cache.shapes.clear();
        }

        cache.shapes.put(key, result);
        return result;
    }

    static Shape shape(Cache cache, Climate.Sampler s, int x, int z) {

        int gx = Math.floorDiv(x, 64) * 64, gz = Math.floorDiv(z, 64) * 64;
        double tx = ProfileSignals.smooth(0, 64, x - gx), tz = ProfileSignals.smooth(0, 64, z - gz);
        return shapeNode(cache, s, gx, gz).mix(shapeNode(cache, s, gx + 64, gz), tx)
            .mix(shapeNode(cache, s, gx, gz + 64).mix(shapeNode(cache, s, gx + 64, gz + 64), tx), tz);
    }

    private UplandTerrainQueries() {

    }
}
