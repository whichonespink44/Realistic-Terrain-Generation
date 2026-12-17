package com.whichonespink.rtg.surface.rock;

/**
 * Selects the regional rock palette and identifies where patch noise can change the selection.
 */
public final class RockRegionSelector {

    private RockRegionSelector() {

    }

    public enum Family {

        NORMAL, DARK
    }

    public static Family family(double selection, double patch) {

        double value = selection + Math.clamp(patch * 2, -1, 1) * .02;
        if (value <= -.15) {
            return Family.DARK;
        }

        return Family.NORMAL;
    }

    public static boolean transition(double selection) {

        return Math.abs(selection + .15) < .02;
    }
}
