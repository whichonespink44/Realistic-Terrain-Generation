package com.whichonespink.rtg.decoration.brush.settings;

/**
 * Controls how a brush's attempts are distributed within a chunk.
 *
 * <p>BrushExecutor uses attempts, including its fractional chance, before choosing surface columns or
 * bank sites. Patch scale and strength control the horizontal noise used to accept those attempts.
 * PlacementFilter supplies additional anchor restrictions rather than object geometry.
 *
 * <p>Construction validates finite ranges and supplies default filters and the BIOME target when absent.
 * These attempt counts are separate from the samples performed inside an individual patch.
 */
public record BrushDistribution(double attempts, double patchScale, double patchStrength, BrushTarget target,
                                PlacementFilter filters) {

    public BrushDistribution(double attempts, double patchScale, double patchStrength, BrushTarget target) {

        this(attempts, patchScale, patchStrength, target, PlacementFilter.defaults());
    }

    public BrushDistribution(double attempts, double patchScale, double patchStrength) {

        this(attempts, patchScale, patchStrength, BrushTarget.BIOME);
    }

    public BrushDistribution {

        filters = filters == null ? PlacementFilter.defaults() : filters;
        target = target == null ? BrushTarget.BIOME : target;
        if (!Double.isFinite(attempts) || attempts < 0 || attempts > 32 || !Double.isFinite(
            patchScale) || patchScale < 8 || patchScale > 512 || !Double.isFinite(
            patchStrength) || patchStrength < 0 || patchStrength > 1) {
            throw new IllegalArgumentException("Invalid distribution limits");
        }
    }
}
