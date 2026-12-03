package com.whichonespink.rtg.decoration.feature.tree.helper;


/**
 * Provides deterministic coordinate hashes and smooth value noise without consuming placement randomness.
 * The seed and horizontal coordinates determine each sample, with interpolation between hashed grid
 * corners for continuous noise.
 *
 * <p>Tree generators can use the hash for spatial variation without shifting their geometry's random
 * sequence. Callers choose the seed and must supply a positive scale for sampled noise.
 */
public final class TreeNoise {

    public static long hash(long seed, int x, int z) {

        long h = seed ^ ((long) x * 0x9E3779B97F4A7C15L) ^ ((long) z * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    public static double unit(long seed, int x, int z) {

        return (hash(seed, x, z) >>> 11) * 0x1.0p-53;
    }

    public static double sample(long seed, double x, double z, double scale) {

        x /= scale;
        z /= scale;
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double tx = x - ix, tz = z - iz;
        tx = tx * tx * (3 - 2 * tx);
        tz = tz * tz * (3 - 2 * tz);
        return lerp(lerp(unit(seed, ix, iz), unit(seed, ix + 1, iz), tx), lerp(unit(seed, ix, iz + 1), unit(seed, ix + 1, iz + 1), tx), tz);
    }

    private static double lerp(double a, double b, double t) {

        return a + (b - a) * t;
    }
}
