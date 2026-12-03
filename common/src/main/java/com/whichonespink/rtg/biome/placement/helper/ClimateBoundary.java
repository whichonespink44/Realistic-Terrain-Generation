package com.whichonespink.rtg.biome.placement.helper;

import java.util.Arrays;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.ProfileSignals;

/**
 * Adds a small, shared temperature variation near the cool woodland and wetland boundary. Placement queries
 * use the adjusted temperature to soften that boundary. This doesn't change terrain height or the sampler's
 * temperature field.
 *
 * <p>The offset reuses the seeded woodland species field at shifted, scaled block coordinates. Its influence
 * fades with distance from the cool threshold, and samples outside that band don't need the woodland field.
 * Offsets are cached per thread and sampler identity. A slot collision replaces the previous coordinate.
 *
 * <p>The rtg.disableCoolClimateVariation system property disables the adjustment when this class is loaded.
 * With variation enabled, sampling inside the band requires RiverRouting with seeded woodland fields.
 */
public final class ClimateBoundary {

    public static final boolean ENABLED = !Boolean.getBoolean("rtg.disableCoolClimateVariation");

    private static final double COOL_EDGE = -0.15;
    private static final double MAX_OFFSET = 0.02;
    private static final int CACHE_SIZE = 4096;
    private static final ThreadLocal<Cache> LOCAL = ThreadLocal.withInitial(Cache::new);

    private ClimateBoundary() {

    }

    private static final class Cache {

        private Climate.Sampler sampler;
        private final long[] keys = new long[CACHE_SIZE];
        private final double[] offsets = new double[CACHE_SIZE];
        private final boolean[] present = new boolean[CACHE_SIZE];
    }

    public static double temperature(Climate.Sampler sampler, int x, int z, double temperature) {

        if (!ENABLED) {
            return temperature;
        }

        double distance = Math.abs(temperature - COOL_EDGE);
        if (distance >= 0.08) {
            return temperature;
        }

        double weight = 1 - ProfileSignals.smooth(0.04, 0.08, distance);
        return temperature + weight * offset(sampler, x, z);
    }

    private static double offset(Climate.Sampler sampler, int x, int z) {

        Cache cache = LOCAL.get();
        if (cache.sampler != sampler) {
            cache.sampler = sampler;
            Arrays.fill(cache.present, false);
        }

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        int slot = (int) ((x * 0x9e3779b9L) ^ (z * 0x85ebca6bL)) & (CACHE_SIZE - 1);
        if (cache.present[slot] && cache.keys[slot] == key) {
            return cache.offsets[slot];
        }

        if (!(sampler.weirdness() instanceof RiverRouting routing) || routing.woodlands() == null) {
            throw new IllegalStateException("Climate boundary requires seeded woodland fields");
        }

        // Reuse a seeded field at a roughly 550-block scale, separate from species selection.
        double noise = routing.woodlands().species().compute(
            new DensityFunction.SinglePointContext(x * 4 + 7919, 128, z * 4 - 15401));
        double offset = MAX_OFFSET * noise;
        cache.keys[slot] = key;
        cache.offsets[slot] = offset;
        cache.present[slot] = true;
        return offset;
    }
}
