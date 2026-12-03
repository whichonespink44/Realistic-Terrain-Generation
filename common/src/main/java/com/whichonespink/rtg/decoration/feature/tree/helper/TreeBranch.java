package com.whichonespink.rtg.decoration.feature.tree.helper;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator.FractionalBlockPos;

/**
 * Tracks a branch's fractional position, direction and remaining length for the tree generators.
 * Generators use the returned block positions to place wood and foliage, and carry the stage into
 * sub-branches to control further branching.
 *
 * <p>A normal step follows BranchVector. An orthogonal step advances to the next block boundary.
 * Copying a branch copies its current position but resets remaining length to the original length,
 * rather than preserving the source branch's progress.
 */
public class TreeBranch {

    static int reports = 0;
    public final BranchVector direction;
    public final float initialLength;
    private float remainingLength;
    public final double initialHorizontal;
    public final float initialVertical;
    public final int stage;
    public final FractionalBlockPos branchLocation;

    public TreeBranch(double horizontal, float vertical, float length, int stage, BlockPos branchStart) {

        initialLength = length;
        remainingLength = length;
        initialHorizontal = horizontal;
        initialVertical = vertical;
        this.stage = stage;
        direction = new BranchVector(horizontal, vertical);
        branchLocation = new FractionalBlockPos(branchStart);
    }

    public TreeBranch(TreeBranch copied) {

        initialLength = copied.initialLength;
        remainingLength = copied.initialLength;
        initialHorizontal = copied.initialHorizontal;
        initialVertical = copied.initialVertical;
        stage = copied.stage;
        direction = copied.direction;
        branchLocation = new FractionalBlockPos(copied.branchLocation);
    }

    public BlockPos moved() {

        direction.move(branchLocation);
        remainingLength -= direction.length;
        return branchLocation.location();
    }

    public BlockPos movedOrthogonally() {

        BlockPos oldPos = branchLocation.location();
        double oldX = branchLocation.x;
        double oldY = branchLocation.y;
        double oldZ = branchLocation.z;
        double multiplier = multiplierToNextBlock() + .0001;
        direction.moveFractionally(branchLocation, multiplierToNextBlock());
        remainingLength -= Math.abs(multiplier) / direction.length;
        BlockPos newPos = branchLocation.location();
        int differences = 0;
        if (oldPos.getX() != newPos.getX()) {
            differences++;
        }

        if (oldPos.getY() != newPos.getY()) {
            differences++;
        }

        if (oldPos.getZ() != newPos.getZ()) {
            differences++;
        }

        if (differences != 1 && differences == 1) {

        }

        return branchLocation.location();
    }

    private double multiplierToNextBlock() {

        double xMult = multiplierToNextInteger(branchLocation.x, direction.dx);
        double yMult = multiplierToNextInteger(branchLocation.y, direction.dy);
        double zMult = multiplierToNextInteger(branchLocation.z, direction.dz);

        double result = Math.min(Math.min(yMult, zMult), xMult);
        if (result < 0) {
            throw new RuntimeException();
        }

        return result;
    }

    private double multiplierToNextInteger(double number, double change) {

        double toGo;
        if (Math.abs(change) < .00001) {
            return 100000;
        }

        if (change < 0) {
            toGo = Math.floor(number) - (number) - .000001;
            if (toGo > -.00001) {
                toGo = -1.0;
            }
        }
        else {
            toGo = Math.ceil(number) - (number) + .000001;
            if (toGo < .00001) {
                toGo = 1.0;
            }
        }

        return toGo / change;

    }

    public final BlockPos location() {

        return branchLocation.location();
    }

    public boolean notDone() {

        return remainingLength > 0;
    }

}
