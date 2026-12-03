package com.whichonespink.rtg.biome.placement.helper;

/**
 * Produces deterministic region keys for biome competition by choosing the nearest seeded, jittered grid site.
 * Callers supply block coordinates and two values that warp those coordinates before the region is chosen.
 * Woodland species and maturity fields are common inputs, but other stages supply different signals or zero.
 *
 * <p>The base grid is 1024 blocks wide. The supplied warp values shift coordinates by their value times
 * 320 blocks, and each site's position is jittered within its cell. Callers can scale coordinates to change
 * the effective region size. This helper doesn't sample terrain or consume a random source.
 *
 * <p>The mixing function is also used independently for placement hashes. Its constants, coordinate arithmetic
 * and nearest-site tie order affect results, so changing them can change biome placement.
 */
public final class RegionalChoice {

    public static long mix(long n) {

        n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
        n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
        return n ^ (n >>> 31);
    }

    private static double unit(long n) {

        return (mix(n) >>> 11) * 0x1.0p-53;
    }

    public static long key(long seed, int blockX, int blockZ, double species, double maturity) {

        double x = (blockX + 320 * species) / 1024.0, z = (blockZ + 320 * maturity) / 1024.0;
        int gx = (int) Math.floor(x), gz = (int) Math.floor(z);
        double best = Double.POSITIVE_INFINITY;
        long chosen = 0;

        // Five by five guarantees the nearest bounded-jitter site, including negative coordinates.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                int xx = gx + dx, zz = gz + dz;
                long cell = mix(seed ^ ((long) xx * 0x9e3779b97f4a7c15L) ^ ((long) zz * 0xc2b2ae3d27d4eb4fL));
                double sx = xx + .5 + (unit(cell) - .5) * .7, sz = zz + .5 + (unit(cell ^ 0x524547494f4eL) - .5) * .7;
                double distance = (x - sx) * (x - sx) + (z - sz) * (z - sz);
                if (distance < best) {
                    best = distance;
                    chosen = cell;
                }
            }
        }

        return chosen;
    }

    private RegionalChoice() {

    }
}
