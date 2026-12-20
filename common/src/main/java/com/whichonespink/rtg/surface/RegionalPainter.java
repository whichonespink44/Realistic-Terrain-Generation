package com.whichonespink.rtg.surface;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.world.level.WorldGenLevel;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.generation.GenerationSeed;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionalBook;
import com.whichonespink.rtg.surface.RegionalSurfaces.Compiled;
import com.whichonespink.rtg.surface.RegionalSurfaces.Plan;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;

/**
 * Shared by native painting and later passes. Only numerical scratch space follows the worker.
 */
public final class RegionalPainter {

    private static final ThreadLocal<BiomeRegions.Scratch> SCRATCH = ThreadLocal.withInitial(BiomeRegions.Scratch::new);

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

            double target = SurfacePatches.quantile(salt, x / scale, z / scale);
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
    }
}
