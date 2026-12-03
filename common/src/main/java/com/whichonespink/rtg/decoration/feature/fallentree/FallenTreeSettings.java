package com.whichonespink.rtg.decoration.feature.fallentree;

import java.util.List;

import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Stores the inclusive length range and weighted block choices for fallen-tree decoration.
 * FallenTrees selects one material and one length for each attempt, then checks the entire line
 * before placement.
 *
 * <p>Construction validates the length range and copies the variant list. Whether a selected block is
 * suitable for static decoration is checked during placement. An empty list or all-zero weights produces
 * no fallen tree.
 */
public record FallenTreeSettings(int minLength, int maxLength, List<WeightedBlock> variants) {

    public FallenTreeSettings {

        if (minLength < 2 || maxLength < minLength || maxLength > 16) {
            throw new IllegalArgumentException("Invalid Fallen Trees lengths");
        }

        variants = variants == null ? List.of() : List.copyOf(variants);
        if (variants.size() > 64) {
            throw new IllegalArgumentException("Too many variants");
        }
    }
}
