package com.whichonespink.rtg.workbench.nursery;

import java.util.Random;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeNoise;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.BetulaPubescensSettings;

/**
 * Describes the tree and sampling layout for a nursery run.
 *
 * <p>Settings validate tree dimensions and materials, derive spacing from the tree's required
 * radius and produce repeatable specimen seeds. Tree-specific generation can interpret dimensions
 * differently, so these aren't universal guarantees of final tree height.</p>
 *
 * <p>Missing optional fields receive defaults. A removed tree enum value falls back to a supported
 * tree and its matching settings so an old nursery file can still be opened.</p>
 */
public record NurserySettings(TreeType tree, int minHeight, int maxHeight, double trunkShare, int spacing,
                              long sampleSeed, String palette, Boolean leavesEnabled,
                              BetulaPubescensSettings slender) {

    public NurserySettings(TreeType tree, int minHeight, int maxHeight, double trunkShare, int spacing, long sampleSeed, String palette, Boolean leavesEnabled) {

        this(tree, minHeight, maxHeight, trunkShare, spacing, sampleSeed, palette, leavesEnabled, null);
    }

    public NurserySettings slender(BetulaPubescensSettings value) {

        return new NurserySettings(tree, minHeight, maxHeight, trunkShare, spacing, sampleSeed, palette, leavesEnabled, value);
    }

    public static final int COUNT = 20;

    public NurserySettings(TreeType tree, int minHeight, int maxHeight, double trunkShare, int spacing, long sampleSeed, String palette) {

        this(tree, minHeight, maxHeight, trunkShare, spacing, sampleSeed, palette, true);
    }

    public NurserySettings(TreeType tree, int minHeight, int maxHeight, double trunkShare, int spacing, long sampleSeed, int palette) {

        this(tree, minHeight, maxHeight, trunkShare, spacing, sampleSeed, TreePalette.legacy(palette));
    }

    public NurserySettings {

        // Removed enum entries deserialize as null. their shape and materials cannot be reused.
        if (tree == null) {
            tree = TreeType.QUERCUS_NIGRA;
            minHeight = tree.min;
            maxHeight = tree.max;
            trunkShare = tree.defaultTrunkShare;
            palette = tree.palette;
            leavesEnabled = true;
            slender = BetulaPubescensSettings.defaults();
        }

        slender = slender == null ? BetulaPubescensSettings.defaults() : slender;
        palette = TreePalette.normalize(palette);
        if (leavesEnabled == null) {
            leavesEnabled = true;
        }

        leavesEnabled = leavesEnabled && tree.hasFoliage();

        if (minHeight < (tree.mushroom() ? 3 : 7) || maxHeight > (tree.mushroom() ? 16 : 48) || minHeight > maxHeight || !Double.isFinite(trunkShare) || trunkShare < .2 || trunkShare > tree.maxTrunkShare() || spacing < 32 || spacing > 128 || palette.isBlank()) {
            throw new IllegalArgumentException("Invalid nursery settings");
        }
    }

    public static NurserySettings defaults() {

        return forTree(TreeType.QUERCUS_NIGRA, 0, 48);
    }

    public static NurserySettings forTree(TreeType tree, long sampleSeed, int spacing) {

        return new NurserySettings(tree, tree.min, tree.max, tree.defaultTrunkShare, spacing, sampleSeed, tree.palette, true);
    }

    public int radius() {

        return tree.nurseryRadius(maxHeight, trunkShare);
    }

    public int effectiveSpacing() {

        return Math.max(spacing, radius() * 2 + 8);
    }

    public long specimenSeed(long worldSeed, int slot) {

        return TreeNoise.hash(worldSeed ^ sampleSeed ^ 0x4E555253455259L, slot, 0);
    }

    public int height(long worldSeed, int slot) {

        return minHeight + new Random(specimenSeed(worldSeed, slot) ^ 0x484549474854L).nextInt(maxHeight - minHeight + 1);
    }
}
