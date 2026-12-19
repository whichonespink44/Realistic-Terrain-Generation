package com.whichonespink.rtg.surface;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.WorldGenLevel;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.RegionalSurfaces.Compiled;
import com.whichonespink.rtg.surface.RegionalSurfaces.Plan;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;

/**
 * Shared by native painting and later passes. Only numerical scratch space follows the worker.
 */
public final class RegionalPainter {

    private static final long PATCH = 0x524547535552464CL;
    private static final long DETAIL = 0x5245474445544149L;
    private static final ThreadLocal<BiomeRegions.Scratch> SCRATCH = ThreadLocal.withInitial(BiomeRegions.Scratch::new);

    // Empirical CDF of the 80/20 two-frequency field at 0.05 intervals, mirrored about zero.
    private static final double[] CDF = {
        .5, .54682, .59298, .63850, .68397, .72947, .77488, .81897, .85931, .89482,
        .92501, .94970, .96841, .98168, .99024, .99546, .99835, .99960, .99996, 1, 1
    };

    private final Map<String, Field> fields;
    private final long seed;
    private final int reach;
    private final boolean extensions;
    private final boolean terrain;

    public RegionalPainter(long seed, SurfaceBook book, RegionalBook regions, RegionalSurfaces surfaces,
                           RegionalSettings settings, double biomeSize) {

        this.seed = seed;
        var changed = new HashMap<String, Field>();
        int maximum = 0;
        boolean extend = false;
        boolean snapshot = false;
        for (var entry : surfaces.plans().entrySet()) {
            String biome = entry.getKey();
            var plan = entry.getValue();
            if (book.variants(biome).isEmpty()) {
                continue;
            }

            BiomeRegions geometry = null;
            if (plan.needsSampling()) {
                geometry = new BiomeRegions(seed, biome, settings.geometry(biome, biomeSize), regions.eligible(biome));
            }

            changed.put(biome,
                new Field(plan, geometry, GenerationSeed.derive(seed, biome, 0, 0), book.patchScale(biome)));
            for (var group : plan.groups()) {
                var features = group.treatment().features();
                if (features.compilesGroundMixes()) {
                    maximum = Math.max(maximum, features.treatment().shallows().reach());
                }

                for (var rule : group.extensions()) {
                    if (rule.enabled()) {
                        extend = true;
                        snapshot |= rule.conditions().distribution() != Distribution.NOISE;
                    }
                }
            }
        }

        fields = Map.copyOf(changed);
        reach = maximum;
        extensions = extend;
        terrain = snapshot;
    }

    public static RegionalPainter forWorld(WorldGenLevel world) {

        if (world.getLevel().getChunkSource().getGenerator().getBiomeSource() instanceof RtgBiomeSource source) {
            return source.regionalPainter(world.getSeed());
        }

        return null;
    }

    public long seed() {

        return seed;
    }

    int reach() {

        return reach;
    }

    boolean extensions() {

        return extensions;
    }

    boolean terrain() {

        return terrain;
    }

    public Field field(String biome) {

        return fields.get(biome);
    }

    public Compiled select(String biome, int x, int z) {

        var field = fields.get(biome);
        return field == null ? null : field.select(x, z);
    }

    public record Field(Plan plan, BiomeRegions regions, long salt, double scale) {

        public Compiled select(int x, int z) {

            if (!plan.needsSampling()) {
                return plan.groups().getFirst();
            }

            var scratch = SCRATCH.get();
            int sole = regions.accumulate(x, z, plan.indices(), scratch);
            if (sole >= 0) {
                return plan.groups().get(sole);
            }

            double target = quantile(x / scale, z / scale);
            double cumulative = 0;
            int last = 0;
            for (int i = 0; i < plan.groups().size(); i++) {
                double weight = scratch.weight(i);
                if (weight > 0) {
                    last = i;
                    cumulative += weight;
                    if (target < cumulative) {
                        break;
                    }
                }
            }

            return plan.groups().get(last);
        }

        private double quantile(double x, double z) {

            double noise = .8 * OpenSimplex2S.noise2(salt ^ PATCH, x, z)
                + .2 * OpenSimplex2S.noise2(salt ^ DETAIL, 3 * x, 3 * z);
            double index = Math.min(Math.abs(noise) * 20, CDF.length - 1);
            int lower = Math.min((int) index, CDF.length - 2);
            double share = CDF[lower] + (index - lower) * (CDF[lower + 1] - CDF[lower]);
            return noise < 0 ? 1 - share : share;
        }
    }
}
