package com.whichonespink.rtg.surface.biome;

import com.whichonespink.rtg.surface.SurfacePatches;

final class ShorePatches {

    static final int REACH = 24;
    private static final double SCALE = 24.0;
    private static final long SHORE = 0x53484f52454cL;

    private ShorePatches() {

    }

    static boolean beach(long seed, int x, int z, double beachDistance, double rockyDistance) {

        double share = beachShare(beachDistance, rockyDistance);
        if (share <= 0 || share >= 1) {
            return share >= 1;
        }

        return SurfacePatches.quantile(seed ^ SHORE, x / SCALE, z / SCALE) < share;
    }

    static double beachShare(double beachDistance, double rockyDistance) {

        double t = Math.clamp(0.5 + (rockyDistance - beachDistance) / (2 * REACH), 0, 1);
        return t * t * (3 - 2 * t);
    }
}
