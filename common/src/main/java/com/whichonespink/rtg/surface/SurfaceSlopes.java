package com.whichonespink.rtg.surface;

import net.minecraft.world.level.levelgen.DensityFunction;

final class SurfaceSlopes {

    private SurfaceSlopes() {

    }

    // Fit a plane to the available height samples when there is no terrain sampler.
    static double local(int[] heights, int x, int z) {

        int x0 = Math.max(0, x - 3), x1 = Math.min(15, x + 3), z0 = Math.max(0, z - 3), z1 = Math.min(15, z + 3);
        double mx = (x0 + x1) * .5, mz = (z0 + z1) * .5, cx = 0, cz = 0, vx = 0, vz = 0;
        for (int zz = z0; zz <= z1; zz++) {
            for (int xx = x0; xx <= x1; xx++) {
                double dx = xx - mx, dz = zz - mz, h = heights[zz * 16 + xx];
                cx += dx * h;
                cz += dz * h;
                vx += dx * dx;
                vz += dz * dz;
            }
        }

        return Math.hypot(cx / vx, cz / vz);
    }

    // The depth gradient spans sixteen blocks, independent of the interpolated regional field.
    static double broad(DensityFunction depth, int x, int z) {

        double dx = 128 * (
            depth.compute(new DensityFunction.SinglePointContext(x + 8, 128, z))
                - depth.compute(new DensityFunction.SinglePointContext(x - 8, 128, z))) / 16;
        double dz = 128 * (
            depth.compute(new DensityFunction.SinglePointContext(x, 128, z + 8))
                - depth.compute(new DensityFunction.SinglePointContext(x, 128, z - 8))) / 16;
        return Math.hypot(dx, dz);
    }
}
