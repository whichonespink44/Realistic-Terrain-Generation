package com.whichonespink.rtg.decoration.feature.sponge;

import com.whichonespink.rtg.decoration.brush.settings.UnderwaterPlacementSettings;

/**
 * Controls water-depth eligibility and optional absorption for sponge patches.
 *
 * <p>BrushOptions supplies these values from the shared saved options. Depth bounds are inclusive and
 * must form an ordered range from one through 128 blocks. The absorb switch enables Sponges' bounded
 * water-removal plan, not native sponge absorption.
 */
public record SpongeSettings(int minDepth, int maxDepth, boolean absorb) {

    public SpongeSettings {

        if (minDepth < 1 || maxDepth > UnderwaterPlacementSettings.MAX_WATER_DEPTH || minDepth > maxDepth) {
            throw new IllegalArgumentException("Invalid sponge depth");
        }
    }
}
