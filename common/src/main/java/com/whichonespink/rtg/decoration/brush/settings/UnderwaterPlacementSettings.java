package com.whichonespink.rtg.decoration.brush.settings;

/**
 * Groups the sampling controls shared by underwater brush planners.
 *
 * <p>Spread and samples choose nearby bed candidates. Depth limits constrain the source-water column,
 * and bankReach controls the nearby exposed-bank requirement, with zero disabling that requirement.
 *
 * <p>UnderwaterSettings validates these values before constructing this record. The record itself
 * doesn't enforce ranges or describe the shape placed at an accepted candidate.
 */
public record UnderwaterPlacementSettings(int spread, int samples, int minDepth, int maxDepth, int bankReach) {

    public static final int MAX_WATER_DEPTH = 128;
}
