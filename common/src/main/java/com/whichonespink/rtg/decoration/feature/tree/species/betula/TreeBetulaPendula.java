package com.whichonespink.rtg.decoration.feature.tree.species.betula;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeBranch;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeMaterials;

/**
 * Builds the tall birch form with a tapered crown, forked branches and hanging leaf strands.
 *
 * <p>Branches change length and ascent with their height in the crown. Longer branches split into stages,
 * adding downward foliage at their ends. Orthogonal leaf paths connect the stepped branches.
 * TreeType supplies the size range, while TreeGenerator and TreeCanvas handle block placement constraints.
 */
public class TreeBetulaPendula extends TreeGenerator {

    protected BlockState trunkLog;

    private float branchLengthening = 0.15f;
    private float shortestBranch = 1.6f;

    private float lowestInterbranch = .3f;
    private float interbranchLengthing = .02f;
    private float leafyLogFrequency = .2f;

    public TreeBetulaPendula() {

        super();
        this.crownSize = 20;
        this.trunkSize = 5;
        TreeMaterials.Picker picker = new TreeMaterials.Picker();
        this.branchBlock = picker.birch.branches;
        this.leavesBlock = picker.birch.leaves;
        this.logBlock = picker.birch.log;
        this.trunkProportionVariability = 0.2f;
        this.lowestVariableTrunkProportion = 0.2f;

    }

    public TreeBetulaPendula(TreeBetulaPendula model) {

        super(model);
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        this.trunkLog = this.getTrunkLog(this.logBlock);

        if (!this.isGroundValid(world, new ArrayList<BlockPos>(Arrays.asList(
            new BlockPos(x + 1, y, z),
            new BlockPos(x - 1, y, z),
            new BlockPos(x, y, z + 1),
            new BlockPos(x, y, z - 1)
        )))) {
            return false;
        }

        int i;
        for (i = 0; i < trunkSize; i++) {

            this.placeTrunkBlock(world, new BlockPos(x, y + i, z), this.generateFlag);
            if (i > 5 && rand.nextInt(7) == 0) {
                int dX = -1 + rand.nextInt(3);
                int dZ = -1 + rand.nextInt(3);

                if (dX == 0 && dZ == 0) {
                    dX = -1 + rand.nextInt(3);
                    dZ = -1 + rand.nextInt(3);
                }

            }
        }

        for (int crownLocation = 0; crownLocation < crownSize; crownLocation++) {
            if (!this.placeTrunkBlock(world, pos.above(crownLocation + trunkSize), this.generateFlag)) {

                return false;
            }

            ;
        }

        buildTrunk(world, rand, x + 1, y, z);
        buildTrunk(world, rand, x - 1, y, z);
        buildTrunk(world, rand, x, y, z + 1);
        buildTrunk(world, rand, x, y, z - 1);

        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 1), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize).east(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize).west(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize).north(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize).south(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 2), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 1).east(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 1).west(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 1).north(), this.leavesBlock, this.generateFlag);
        this.placeLeavesBlock(world, pos.above(crownSize + trunkSize + 1).south(), this.leavesBlock, this.generateFlag);

        float height = (float) crownSize - 1f;

        double horizontalDirection = rand.nextFloat() * Math.PI * 2.0;
        int placedBranches = 0;
        while (height > 0) {

            float ascent = 0.5f + height / (float) crownSize * .6f + rand.nextFloat() * 0.2f;

            float branchLengthFromTop = this.shortestBranch + this.branchLengthening * ((float) crownSize - height) * 1.25f;
            float branchLengthFromBottom = this.shortestBranch + this.branchLengthening * (height) * 1.75f;

            float branchLength = Math.min(branchLengthFromTop, branchLengthFromBottom);

            BlockPos branchStart = pos.above(trunkSize + (int) height - 1);
            if (branchLength < 2f) {
                TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength, 2, branchStart);
                makeLeafBranch(branch, world, rand);
            }
            else if (branchLength < 4) {
                branchLength -= 1.0f;
                TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength, 2, branchStart);
                makeLeafyLogBranch(branch, world, rand);
            }
            else {
                branchLength -= 1.5f;
                branchLength *= .8;
                TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength, 1, branchStart);
                makeLeafyLogBranch(branch, world, rand);
            }

            horizontalDirection += 1.85f + rand.nextFloat();
            if (horizontalDirection > Math.PI * 2.0) {
                horizontalDirection -= Math.PI * 2.0;
            }

            float branchDrop = this.lowestInterbranch + this.interbranchLengthing * ((float) placedBranches);
            height -= (branchDrop) * (1f + rand.nextFloat());
            placedBranches++;

        }

        return true;
    }

    public float estimatedSize() {

        float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize) / 2.5f;
        return branchLength * branchLength / 15f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize) / 1.5f;
        int extension = (int) Math.ceil(branchLength);
        return extension;
    }

    public TreeGenerator setCrownSize(int size) {

        this.crownSize = size;
        return this;

    }

    private void makeLeafyLogBranch(TreeBranch branch, TreeCanvas world, Random rand) {

        TreeBranch leafConnections = new TreeBranch(branch);
        while (branch.notDone()) {
            BlockPos oldLocation = branch.location();
            BlockPos location = branch.moved();

            if (!this.placeLogBlock(world, location, this.branchBlock, this.generateFlag)) {
                return;
            }

            if (oldLocation.getY() != location.getY()) {

                BlockPos bridgeLocation = new BlockPos(location.getX(), oldLocation.getY(), location.getZ());
                this.placeLeavesBlock(world, bridgeLocation, this.leavesBlock, this.generateFlag);
                if (oldLocation.getX() != location.getX()) {

                    bridgeLocation = new BlockPos(oldLocation.getX(), oldLocation.getY(), location.getZ());
                    this.placeLeavesBlock(world, bridgeLocation, this.leavesBlock, this.generateFlag);

                }

                if (oldLocation.getZ() != location.getZ()) {

                    bridgeLocation = new BlockPos(location.getX(), oldLocation.getY(), oldLocation.getZ());
                    this.placeLeavesBlock(world, bridgeLocation, this.leavesBlock, this.generateFlag);

                }
            }

            this.placeLeavesBlock(world, branch.location().above(), this.leavesBlock, this.generateFlag);
            float branchLeafFrequency = this.leafyLogFrequency * (float) branch.stage;
            if (rand.nextFloat() < branchLeafFrequency) {
                this.placeLeavesBlock(world, location.above(), this.leavesBlock, this.generateFlag);
            }

            if (rand.nextFloat() < branchLeafFrequency) {
                this.placeLeavesBlock(world, location.east(), this.leavesBlock, this.generateFlag);
            }

            if (rand.nextFloat() < branchLeafFrequency) {
                this.placeLeavesBlock(world, location.west(), this.leavesBlock, this.generateFlag);
            }

            if (rand.nextFloat() < branchLeafFrequency) {
                this.placeLeavesBlock(world, location.north(), this.leavesBlock, this.generateFlag);
            }

            if (rand.nextFloat() < branchLeafFrequency) {
                this.placeLeavesBlock(world, location.south(), this.leavesBlock, this.generateFlag);
            }
        }

        while (leafConnections.notDone()) {
            this.placeLeavesBlock(world, leafConnections.movedOrthogonally(), this.leavesBlock, this.generateFlag);
        }

        if (branch.stage == 1) {

            {
                double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.3f;
                float leftAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.8f;
                float leftLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(leftBranch, world, rand);
            }
            {
                double rightDirection = branch.initialHorizontal - .8f + rand.nextFloat() * 0.3f;
                float rightAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.8f;
                float rightLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(rightBranch, world, rand);
            }

            {
                double downDirection = branch.initialHorizontal - .15f + rand.nextFloat() * 0.3f;
                float downAscent = -2.4f + rand.nextFloat() * 0.8f;
                float downLength = 1.4f * (.9f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(downDirection, downAscent, downLength, branch.stage + 1, branch.location());
                makeLeafBranch(rightBranch, world, rand);
            }
        }

        if (branch.stage == 2) {

            {
                double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.5f;
                float leftAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.4f;
                float leftLength = 1.2f * (.9f + rand.nextFloat() * 0.2f);
                TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
                makeLeafBranch(leftBranch, world, rand);
            }
            {
                double rightDirection = branch.initialHorizontal - 1f + rand.nextFloat() * 0.5f;
                float rightAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.4f;
                float rightLength = 1.2f * (.9f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
                makeLeafBranch(rightBranch, world, rand);
            }

            {
                double downDirection = branch.initialHorizontal - .15f + rand.nextFloat() * 0.3f;
                float downAscent = -2.4f + rand.nextFloat() * 0.8f;
                float downLength = 1.4f * (.9f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(downDirection, downAscent, downLength, branch.stage + 1, branch.location());
                makeLeafBranch(rightBranch, world, rand);
            }
        }
    }

    private void makeLeafBranch(TreeBranch branch, TreeCanvas world, Random rand) {

        while (branch.notDone()) {
            BlockPos place = branch.movedOrthogonally();

            if (!this.placeLeavesBlock(world, place, this.leavesBlock, this.generateFlag)) {
                return;
            }

        }
    }

    public void buildBranch(TreeCanvas world, Random rand, int x, int y, int z, int dX, int dZ, int logLength, int leaveSize) {

        if (logLength == 3 && Math.abs(dX) + Math.abs(dZ) == 2) {
            logLength--;
        }

        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                for (int k = 0; k < 2; k++) {
                    if (Math.abs(i) + Math.abs(j) + Math.abs(k) < leaveSize + 1) {
                        buildLeaves(world, x + i + (dX * logLength), y + k, z + j + (dZ * logLength));
                    }
                }
            }
        }

        for (int m = 1; m <= logLength; m++) {
            this.placeLogBlock(world, new BlockPos(x + (dX * m), y, z + (dZ * m)), this.logBlock, this.generateFlag);
        }
    }

}
