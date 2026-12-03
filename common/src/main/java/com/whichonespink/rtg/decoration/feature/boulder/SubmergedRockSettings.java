package com.whichonespink.rtg.decoration.feature.boulder;


/**
 * Exposes the size and height ranges for submerged slab shapes.
 *
 * <p>UnderwaterSettings constructs this view after validating the shared saved fields. The underwater
 * placement helper samples size and passes it to SubmergedRockPlacement, which samples height separately
 * and interprets it in half-block units.
 *
 * <p>This record doesn't validate independently or contain the palette and water-depth restrictions.
 */
public record SubmergedRockSettings(int minSize, int maxSize, int minHeight, int maxHeight) {

}
