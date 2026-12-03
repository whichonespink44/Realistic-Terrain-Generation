package com.whichonespink.rtg.decoration.feature.cobweb;

import net.minecraft.resources.Identifier;

/**
 * Sets the neighbour count, sampled height range and support filter for cobweb patches.
 *
 * <p>One through six matching neighbours are required. searchHeight allows an offset from zero through
 * 32 blocks above the patch anchor. The attachment string is either empty for the shared default support
 * test, a block identifier or a tag identifier prefixed with #.
 *
 * <p>These values come from BrushOptions. Identifier syntax is checked here, while matching happens
 * against actual neighbouring blocks during placement.
 */
public record CobwebSettings(int minAttachment, int searchHeight, String attachment) {

    public CobwebSettings {

        attachment = attachment == null ? "" : attachment;
        if (!attachment.isEmpty()) {
            Identifier.parse(attachment.startsWith("#") ? attachment.substring(1) : attachment);
        }
        if (minAttachment < 1 || minAttachment > 6 || searchHeight < 0 || searchHeight > 32) {
            throw new IllegalArgumentException("Invalid cobweb attachment settings");
        }
    }
}
