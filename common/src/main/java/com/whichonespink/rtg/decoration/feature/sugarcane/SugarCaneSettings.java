package com.whichonespink.rtg.decoration.feature.sugarcane;

/**
 * Controls whether a sugar-cane patch may plan an irrigation block.
 *
 * <p>BrushOptions carries this switch in the saved options payload. The sugar-cane planner still checks
 * column clearance and searches for a suitable enclosed water position when irrigation is needed.
 * Enabling the switch doesn't guarantee that an attempt can be placed.
 */
public record SugarCaneSettings(boolean createWater) {

}
