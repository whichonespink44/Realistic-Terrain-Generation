package com.whichonespink.rtg.decoration.region;

/**
 * Cell spacing in blocks and transition reach as a fraction of that spacing.
 */
public record RegionGeometry(double size, double blending) {

    public static final double MAX_BLENDING = 0.4;
    public static final double SITE_JITTER = 0.2;

    public RegionGeometry {

        if (!Double.isFinite(size) || size < 16 || size > 1_000_000) {
            throw new IllegalArgumentException("Region size must be between 16 and 1000000 blocks");
        }

        if (!Double.isFinite(blending) || blending < 0 || blending > MAX_BLENDING) {
            throw new IllegalArgumentException("Region blending must be between 0 and " + MAX_BLENDING);
        }
    }

    public double guaranteedCoreRadius() {

        // Sites are at least 0.6 cells apart; distance gaps shrink by at most twice the travelled distance.
        return (1 - 2 * SITE_JITTER - blending) * size * 0.5;
    }
}
