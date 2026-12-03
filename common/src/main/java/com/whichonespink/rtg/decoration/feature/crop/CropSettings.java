package com.whichonespink.rtg.decoration.feature.crop;

/**
 * Controls crop soil conversion, irrigation and the requested age range.
 *
 * <p>BrushOptions creates this feature-specific view for the crop planner. Ages must form an ordered
 * range within zero through seven. The planner handles the selected crop's supported ages and decides
 * whether soil or water changes can be included in the placement plan.
 */
public record CropSettings(boolean convertSoil, boolean createWater, int minAge, int maxAge) {

    public CropSettings {

        if (minAge < 0 || maxAge > 7 || minAge > maxAge) {
            throw new IllegalArgumentException("Invalid crop ages");
        }
    }
}
