package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;

/**
 * Independent specimen draft; recipe placement is never part of these edits.
 */
public final class TreeDetailModel {

    public enum Control {

        MIN_SIZE("Minimum size", 5, 48), MAX_SIZE("Maximum size", 5, 48),
        TRUNK("Trunk proportion", .2, 1.1), MIN_ROOT("Minimum root height", 1, 8),
        MAX_ROOT("Maximum root height", 1, 8), BRANCH("Branch length", 1, 20),
        FOLIAGE("Foliage amount", 0, 2), TAPER("Taper length", 0, 8),
        FREQUENCY("Branch frequency", 0, 2), LEAN("Lean amount", 0, 4);

        final String label;
        final double min, max;

        Control(String label, double min, double max) {

            this.label = label;
            this.min = min;
            this.max = max;
        }
    }

    private TreeBrushSettings.Variant variant;
    private int manualSampleSize;
    private boolean randomSampleSize;

    public TreeDetailModel(TreeBrushSettings.Variant variant) {

        this.variant = variant;
        manualSampleSize = (variant.minHeight() + variant.maxHeight()) / 2;
    }

    public TreeBrushSettings.Variant variant() {

        return variant;
    }

    public void variant(TreeBrushSettings.Variant value) {

        if (value.generator() != variant.generator()) {
            throw new IllegalArgumentException("Cannot change the inspected generator");
        }

        variant = value;
    }

    public boolean randomSampleSize() {

        return randomSampleSize;
    }

    public void randomSampleSize(boolean value) {

        randomSampleSize = value;
    }

    public int sampleSize(long seed) {

        if (randomSampleSize) {
            return variant.minHeight() + new Random(seed).nextInt(variant.maxHeight() - variant.minHeight() + 1);
        }

        return Math.clamp(manualSampleSize, variant.minHeight(), variant.maxHeight());
    }

    public void manualSampleSize(int value) {

        if (value < variant.minHeight() || value > variant.maxHeight()) {
            throw new IllegalArgumentException("Sample size must be within the minimum and maximum size");
        }

        manualSampleSize = value;
    }

    public List<Control> controls() {

        TreeType tree = variant.generator();
        List<Control> result = new ArrayList<>();
        boolean fixed = tree == TreeType.VANILLA_MEGA_JUNGLE || tree == TreeType.SALIX_MYRTILLOIDES;
        if (!fixed) {
            result.add(Control.MIN_SIZE);
            result.add(Control.MAX_SIZE);
            if (!tree.mushroom() && (!tree.rootedOptions() || variant.roots() == null)) {
                result.add(Control.TRUNK);
            }
        }

        if (tree.rootedOptions() && variant.roots() != null) {
            result.add(Control.MIN_ROOT);
            result.add(Control.MAX_ROOT);
            result.add(Control.BRANCH);
        }

        if (tree.slenderOptions()) {
            result.add(Control.FOLIAGE);
            result.add(Control.TAPER);
            result.add(Control.FREQUENCY);
            if (tree == TreeType.SLENDER_BIRCH_LEANING_LEAFIER) {
                result.add(Control.LEAN);
            }
        }

        return List.copyOf(result);
    }

    public double value(Control control) {

        return switch (control) {
            case MIN_SIZE -> variant.minHeight();
            case MAX_SIZE -> variant.maxHeight();
            case TRUNK -> variant.trunkShare();
            case MIN_ROOT -> variant.roots().minRootHeight();
            case MAX_ROOT -> variant.roots().maxRootHeight();
            case BRANCH -> variant.roots().branchLength();
            case FOLIAGE -> variant.slender().foliageAmount();
            case TAPER -> variant.slender().taperLength();
            case FREQUENCY -> variant.slender().branchFrequency();
            case LEAN -> variant.slender().leanAmount();
        };
    }

    public double minimum(Control control) {

        if (variant.generator().mushroom() && (control == Control.MIN_SIZE || control == Control.MAX_SIZE)) {
            return 3;
        }

        if ((control == Control.MIN_SIZE || control == Control.MAX_SIZE) && !variant.generator().rootedOptions()) {
            return 7;
        }

        return control.min;
    }

    public double maximum(Control control) {

        if (variant.generator().mushroom() && (control == Control.MIN_SIZE || control == Control.MAX_SIZE)) {
            return 16;
        }

        return control == Control.TRUNK ? variant.generator().maxTrunkShare() : control.max;
    }

    public void change(Control control, double value) {

        if (!controls().contains(control) || !Double.isFinite(value) || value < minimum(control) || value > maximum(control)) {
            throw new IllegalArgumentException("Invalid " + control.label);
        }

        variant = switch (control) {
            case MIN_SIZE -> variant.minHeight(value);
            case MAX_SIZE -> variant.maxHeight(value);
            case TRUNK -> variant.trunkShare(value);
            case MIN_ROOT -> variant.roots(variant.roots().minRootHeight((int) Math.round(value)));
            case MAX_ROOT -> variant.roots(variant.roots().maxRootHeight((int) Math.round(value)));
            case BRANCH -> variant.roots(variant.roots().branchLength((int) Math.round(value)));
            case FOLIAGE -> variant.slender(variant.slender().foliageAmount(value));
            case TAPER -> variant.slender(variant.slender().taperLength(value));
            case FREQUENCY -> variant.slender(variant.slender().branchFrequency(value));
            case LEAN -> variant.slender(variant.slender().leanAmount(value));
        };
    }
}
