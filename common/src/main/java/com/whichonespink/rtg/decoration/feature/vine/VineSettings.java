package com.whichonespink.rtg.decoration.feature.vine;

import net.minecraft.resources.Identifier;

/**
 * Controls the sampled attachment height and support filter for vine patches.
 *
 * <p>searchHeight is an inclusive maximum offset above the patch anchor, limited to 32 blocks.
 * An empty attachment string uses PlacementSupport's default solid-block or leaf test. Otherwise it
 * names a block or a tag prefixed with #.
 *
 * <p>Construction checks syntax and range. The vine planner still requires a sturdy supporting face
 * and a surviving vine state.
 */
public record VineSettings(int searchHeight, String attachment) {

    public VineSettings {

        attachment = attachment == null ? "" : attachment;
        if (!attachment.isEmpty()) {
            Identifier.parse(attachment.startsWith("#") ? attachment.substring(1) : attachment);
        }
        if (searchHeight < 0 || searchHeight > 32) {
            throw new IllegalArgumentException("Invalid vine search height");
        }
    }
}
