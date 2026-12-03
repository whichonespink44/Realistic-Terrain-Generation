package com.whichonespink.rtg.decoration.brush.settings;

import net.minecraft.resources.Identifier;

/**
 * Pairs a block identifier with its relative palette weight.
 *
 * <p>Weights range from zero to 100 but don't need to add up to 100 across a palette. Zero leaves an
 * entry present without giving it a share of weighted selection.
 *
 * <p>Construction checks identifier syntax and weight bounds. It doesn't resolve the block registry
 * or decide whether the material is suitable for a particular decoration.
 */
public record WeightedBlock(String block, int weight) {

    public WeightedBlock {

        Identifier.parse(block);
        if (weight < 0 || weight > 100) {
            throw new IllegalArgumentException("Invalid variant weight");
        }
    }
}
