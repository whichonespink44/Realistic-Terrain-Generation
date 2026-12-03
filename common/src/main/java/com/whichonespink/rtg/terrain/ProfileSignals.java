package com.whichonespink.rtg.terrain;

import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Defines the broad profile transitions shared by terrain construction and biome selection.
 *
 * <p>Erosion controls the lowland and mountain weights, while continentalness controls the transition
 * between ocean and land. The remaining land weight belongs to uplands. TerrainFunctions uses the same
 * profile endpoints when writing density-function splines, so profile-based biome selection can follow
 * the terrain's broad regions.
 *
 * <p>The smooth helper is also used for geographic blends elsewhere in RTG. The diagnostic weights
 * describe these broad profiles, not every local influence or the final biome at a position.
 */
public final class ProfileSignals {

    public static final double LOW_START = .05, LOW_FULL = .4, MOUNTAIN_FULL = -.45, MOUNTAIN_START = -.1;

    public static double smooth(double start, double end, double value) {

        double t = Math.clamp((value - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * Broad profile contributions at one position, including the ocean-to-land transition.
     *
     * <p>The dominant label is for diagnostics. Ties keep the first profile in ocean, plains,
     * uplands, mountain order.
     */
    public record Weights(double oceanCoast, double plains, double uplands, double mountains) {

        public String dominant() {

            double max = oceanCoast;
            String name = "Ocean/coast";
            if (plains > max) {
                max = plains;
                name = "Lowland plains";
            }

            if (uplands > max) {
                max = uplands;
                name = "Uplands";
            }

            if (mountains > max) {
                name = "Rugged mountains";
            }

            return name;
        }
    }

    public static Weights weights(double continentalness, double erosion, GenerationSettings.CoastSettings coast) {

        double land = smooth(coast.oceanAt(), coast.landAt(), continentalness), low = lowland(erosion), high = mountain(erosion);
        return new Weights(1 - land, land * low, land * (1 - low - high), land * high);
    }

    public static double lowland(double erosion) {

        return smooth(LOW_START, LOW_FULL, erosion);
    }

    public static double mountain(double erosion) {

        return 1 - smooth(MOUNTAIN_FULL, MOUNTAIN_START, erosion);
    }
}
