package com.whichonespink.rtg.decoration.feature.tree.helper;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator.FractionalBlockPos;

/**
 * Describes a branch step from a horizontal angle in radians and a vertical rise.
 * The largest absolute component is scaled to one, so this isn't a unit-length vector. TreeBranch uses
 * the resulting length when tracking how much branch remains.
 *
 * <p>Movement updates the supplied fractional position in place. This helper doesn't round positions
 * or place blocks.
 */
public class BranchVector {

    public final double dx;
    public final double dy;
    public final double dz;
    public final double length;

    public BranchVector(double horizontalDirection, float verticalShift) {

        double trialDx = Math.cos(horizontalDirection);
        double trialDz = Math.sin(horizontalDirection);
        double trialDy = verticalShift;

        double longestDirection = Math.max(Math.abs(trialDx), Math.abs(trialDy));
        longestDirection = Math.max(longestDirection, Math.abs(trialDz));
        dx = trialDx / longestDirection;
        dy = trialDy / longestDirection;
        dz = trialDz / longestDirection;
        length = Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public void move(FractionalBlockPos moved) {

        moved.x += dx;
        moved.y += dy;
        moved.z += dz;
    }

    public void moveFractionally(FractionalBlockPos moved, double proportion) {

        moved.x += dx * proportion;
        moved.y += dy * proportion;
        moved.z += dz * proportion;

    }

}
