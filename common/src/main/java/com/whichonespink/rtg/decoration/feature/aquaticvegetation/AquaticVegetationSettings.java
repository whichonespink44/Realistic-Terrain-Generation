package com.whichonespink.rtg.decoration.feature.aquaticvegetation;

import com.whichonespink.rtg.decoration.brush.settings.UnderwaterPlacementSettings;

/**
 * Sets the accepted water-depth range for aquatic vegetation patches.
 *
 * <p>BrushOptions constructs this feature-specific view from its saved depth fields. Both bounds are
 * inclusive, ordered and limited to one through 128 blocks. AquaticVegetation applies them to the
 * source-water depth measured at a candidate.
 */
public record AquaticVegetationSettings(int minDepth, int maxDepth) {

    public AquaticVegetationSettings {

        if (minDepth < 1 || maxDepth > UnderwaterPlacementSettings.MAX_WATER_DEPTH || minDepth > maxDepth) {
            throw new IllegalArgumentException("Invalid aquatic vegetation depth");
        }
    }
}
