package com.whichonespink.rtg.decoration.feature.tree.settings;


/**
 * Stores root-height bounds and branch length for Ceiba pentandra and Rhizophora mucronata.
 * TreeType uses the height range to choose the trunk/root section independently of the usual trunk
 * share, and passes branch length into the selected generator.
 *
 * <p>Values are validated on construction. Changing one height bound adjusts the other when necessary
 * to keep the range ordered, returning a new settings value.
 */
public record RootedTreeSettings(int minRootHeight, int maxRootHeight, int branchLength) {

    public RootedTreeSettings {

        if (minRootHeight < 1 || maxRootHeight > 8 || minRootHeight > maxRootHeight || branchLength < 1 || branchLength > 20) {
            throw new IllegalArgumentException("Invalid rooted tree settings");
        }
    }

    public static RootedTreeSettings defaults() {

        return new RootedTreeSettings(2, 3, 5);
    }

    public RootedTreeSettings minRootHeight(int value) {

        return new RootedTreeSettings(value, Math.max(maxRootHeight, value), branchLength);
    }

    public RootedTreeSettings maxRootHeight(int value) {

        return new RootedTreeSettings(Math.min(minRootHeight, value), value, branchLength);
    }

    public RootedTreeSettings branchLength(int value) {

        return new RootedTreeSettings(minRootHeight, maxRootHeight, value);
    }

}
