package com.whichonespink.rtg.decoration.feature.tree.settings;

import java.util.List;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.BetulaPubescensSettings;

/**
 * Stores spacing and weighted tree variants for an authored tree brush.
 * TreePlacement chooses a variant by relative weight, checks nearby trunks using spacing, and passes
 * the selected geometry and materials through TreeType.
 *
 * <p>Variant heights and trunk shares are generator inputs, not guaranteed final bounding boxes.
 * Species-specific settings and exact material overrides travel with each variant. Palette and block
 * IDs are checked for valid syntax here, with availability checked during placement.
 *
 * <p>The variant list is immutable. An empty list or variants with no positive weight produce no tree
 * attempt, and a null birch-settings value uses the default shape controls.
 */
public record TreeBrushSettings(int spacing, List<Variant> variants) {

    public TreeBrushSettings {

        if (spacing < 0 || spacing > 12) {
            throw new IllegalArgumentException("Invalid tree spacing");
        }

        variants = variants == null ? List.of() : List.copyOf(variants);
        if (variants.size() > 64) {
            throw new IllegalArgumentException("Too many tree variants");
        }
    }

    public record Variant(TreeType generator, String palette, int weight, int minHeight, int maxHeight,
                          double trunkShare, boolean leaves, BetulaPubescensSettings slender, RootedTreeSettings roots,
                          String woodBlock, String foliageBlock) {

        public Variant(TreeType generator, String palette, int weight, int minHeight, int maxHeight, double trunkShare, boolean leaves, BetulaPubescensSettings slender, RootedTreeSettings roots) {

            this(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, slender, roots, null, null);
        }

        public Variant(TreeType generator, String palette, int weight, int minHeight, int maxHeight, double trunkShare, boolean leaves, BetulaPubescensSettings slender) {

            this(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, slender, null);
        }

        public Variant(TreeType generator, String palette, int weight, int minHeight, int maxHeight, double trunkShare, boolean leaves) {

            this(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, null);
        }

        public Variant {

            slender = slender == null ? BetulaPubescensSettings.defaults() : slender;
            if (generator == null || palette == null || palette.isBlank() || weight < 0 || weight > 100 || minHeight < minimumHeight(generator)
                || maxHeight > (generator.mushroom() ? 16 : 48) || minHeight > maxHeight || !Double.isFinite(trunkShare) || trunkShare < .2 || trunkShare > generator.maxTrunkShare()) {
                throw new IllegalArgumentException("Invalid tree variant");
            }

            leaves = leaves && generator.hasFoliage();
            net.minecraft.resources.Identifier.parse(palette);
            if (woodBlock != null) {
                net.minecraft.resources.Identifier.parse(woodBlock);
            }

            if (foliageBlock != null) {
                net.minecraft.resources.Identifier.parse(foliageBlock);
            }
        }

        private static int minimumHeight(TreeType generator) {

            if (generator.mushroom()) {
                return 3;
            }

            if (generator.rootedOptions()) {
                return 5;
            }
            else {
                return 7;
            }
        }

        public static Variant defaults(TreeType tree) {

            return new Variant(tree, tree.palette, 50, tree.rootedOptions() ? 5 : tree.min, tree.rootedOptions() ? 8 : tree.max, tree.defaultTrunkShare, true, null, tree.rootedOptions() ? RootedTreeSettings.defaults() : null);
        }

        public Variant roots(RootedTreeSettings value) {

            return new Variant(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, slender, value, woodBlock, foliageBlock);
        }

        public Variant slender(BetulaPubescensSettings value) {

            return new Variant(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, value, roots, woodBlock, foliageBlock);
        }

        public Variant palette(String value) {

            return new Variant(generator, value, weight, minHeight, maxHeight, trunkShare, leaves, slender, roots, woodBlock, foliageBlock);
        }

        public Variant leaves(boolean value) {

            return new Variant(generator, palette, weight, minHeight, maxHeight, trunkShare, value, slender, roots, woodBlock, foliageBlock);
        }

        public Variant weight(double value) {

            int rounded = (int) Math.round(value);
            return new Variant(generator, palette, rounded, minHeight, maxHeight, trunkShare, leaves, slender,
                roots, woodBlock, foliageBlock);
        }

        public Variant minHeight(double value) {

            int rounded = (int) Math.round(value);
            return new Variant(generator, palette, weight, rounded, Math.max(rounded, maxHeight), trunkShare,
                leaves, slender, roots, woodBlock, foliageBlock);
        }

        public Variant maxHeight(double value) {

            int rounded = (int) Math.round(value);
            return new Variant(generator, palette, weight, Math.min(rounded, minHeight), rounded, trunkShare,
                leaves, slender, roots, woodBlock, foliageBlock);
        }

        public Variant trunkShare(double value) {

            return new Variant(generator, palette, weight, minHeight, maxHeight, value, leaves, slender, roots,
                woodBlock, foliageBlock);
        }

        public Variant materials(String wood, String foliage) {

            return new Variant(generator, palette, weight, minHeight, maxHeight, trunkShare, leaves, slender, roots, wood, foliage);
        }
    }

    public static TreeBrushSettings defaults() {

        return new TreeBrushSettings(4, List.of(Variant.defaults(TreeType.QUERCUS_FALCATA)));
    }

    public TreeBrushSettings variants(List<Variant> v) {

        return new TreeBrushSettings(spacing, v);
    }
}
