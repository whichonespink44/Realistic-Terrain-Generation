package com.whichonespink.rtg.generation.protection;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Answers whether a carver should leave a block intact for one carving context.
 * Legacy cave protection retains its Y62 ceiling and eighteen-block nominal cover.
 * With cave protection disabled, canyon protection uses only the cover check at every height.
 *
 * <p>Nominal heights come from the sampler's depth function and are cached by horizontal block coordinate.
 * The cache belongs to this context and doesn't read neighbouring chunks. This controls carvers, not the
 * noise caves already represented in terrain density.
 */
public final class CarverSurfaceProtection {

    private final boolean enabled;
    private final boolean protectRavines;
    private final RandomState random;
    private final Long2DoubleOpenHashMap heights = new Long2DoubleOpenHashMap();

    public CarverSurfaceProtection(boolean enabled, RandomState random) {

        this(enabled, enabled, random);
    }

    public CarverSurfaceProtection(boolean enabled, boolean protectRavines, RandomState random) {

        this.protectRavines = protectRavines;
        this.enabled = enabled;
        this.random = random;
    }

    public boolean protect(int x, int y, int z) {

        return protect(x, y, z, false);
    }

    public boolean protect(int x, int y, int z, boolean canyon) {

        if (canyon ? !protectRavines : !enabled) {
            return false;
        }

        if (enabled && y > GenerationProtection.MAX_CAVE_Y) {
            return true;
        }

        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        if (!heights.containsKey(key)) {
            heights.put(key,
                128 + 128 * random.sampler().depth().compute(new DensityFunction.SinglePointContext(x, 128, z)));
        }

        return protectRoof(heights.get(key), y);
    }

    private static boolean protectRoof(double nominalSurface, int y) {

        return y > nominalSurface - 18;
    }
}
