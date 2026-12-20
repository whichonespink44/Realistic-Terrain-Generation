package com.whichonespink.rtg.surface;

import com.whichonespink.rtg.noise.OpenSimplex2S;

public final class SurfacePatches {

    private static final long PATCH = 0x524547535552464CL;
    private static final long DETAIL = 0x5245474445544149L;

    // Empirical CDF of the 80/20 two-frequency field at 0.05 intervals, mirrored about zero.
    private static final double[] CDF = {
        .5, .54682, .59298, .63850, .68397, .72947, .77488, .81897, .85931, .89482,
        .92501, .94970, .96841, .98168, .99024, .99546, .99835, .99960, .99996, 1, 1
    };

    private SurfacePatches() {

    }

    // Coordinates are in patch units. Callers supply their own seed and treatment shares.
    public static double quantile(long salt, double x, double z) {

        double noise = .8 * OpenSimplex2S.noise2(salt ^ PATCH, x, z)
            + .2 * OpenSimplex2S.noise2(salt ^ DETAIL, 3 * x, 3 * z);
        double index = Math.min(Math.abs(noise) * 20, CDF.length - 1);
        int lower = Math.min((int) index, CDF.length - 2);
        double share = CDF[lower] + (index - lower) * (CDF[lower + 1] - CDF[lower]);
        return noise < 0 ? 1 - share : share;
    }
}
