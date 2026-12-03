package com.whichonespink.rtg.generation;

import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;

/**
 * Shares the shallow water footprint and its covered riverbed support within one generation context.
 */
public final class RiverBedSupport {

    private final RiverRouting routing;
    private final DensityFunction depth;
    private final int sea;
    private final boolean cache;
    private long[] keys;
    private double[] footprints;
    private byte[] states;
    private byte[] covered;

    public RiverBedSupport(RiverRouting routing, DensityFunction depth, int sea, boolean cache) {

        this.routing = routing;
        this.depth = depth;
        this.sea = sea;
        this.cache = cache;
    }

    public boolean water(int x, int z) {

        return footprint(x, z) < 0;
    }

    public boolean supports(int x, int y, int z) {

        // Water ends at sea - 7. Preserve it and support only the narrow band below.
        int top = sea - 8;
        if (y > top || y < top - 4 || routing.passageWater().minValue() >= 0) {
            return false;
        }

        double value = footprint(x, z);
        if (value >= 0) {
            return false;
        }

        // The existing footprint tapers the underside towards the channel edges.
        int thickness = 2 + (int) Math.floor(3 * Math.sqrt(Math.clamp(-value, 0, 1)));
        if (y <= top - thickness) {
            return false;
        }

        if (!cache) {
            return covered(x, z);
        }

        int slot = slot(x, z);
        if (covered[slot] == 0) {
            covered[slot] = (byte) (covered(x, z) ? 1 : 2);
        }

        return covered[slot] == 1;
    }

    private boolean covered(int x, int z) {

        double height = 128 + 128 * depth.compute(new DensityFunction.SinglePointContext(x, 128, z));
        return height > sea + RiverPassageDensity.MAXIMUM_CLEARANCE + 4;
    }

    private double footprint(int x, int z) {

        if (routing.passageWater().minValue() >= 0) {
            return 1;
        }

        if (!cache) {
            return routing.passageWater().compute(new DensityFunction.SinglePointContext(x, sea, z));
        }

        if (keys == null) {
            keys = new long[256];
            footprints = new double[256];
            states = new byte[256];
            covered = new byte[256];
        }

        int slot = slot(x, z);
        long key = ((long) x << 32) | (z & 0xffffffffL);
        if (states[slot] == 0 || keys[slot] != key) {
            keys[slot] = key;
            footprints[slot] = routing.passageWater().compute(new DensityFunction.SinglePointContext(x, sea, z));
            states[slot] = 1;
            covered[slot] = 0;
        }

        return footprints[slot];
    }

    private static int slot(int x, int z) {

        return ((x & 15) << 4) | (z & 15);
    }
}
