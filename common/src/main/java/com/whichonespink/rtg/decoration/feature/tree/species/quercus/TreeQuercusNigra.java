package com.whichonespink.rtg.decoration.feature.tree.species.quercus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeBranch;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the tall oak form with a central stem and several stages of leafy branch forks.
 *
 * <p>Branch spacing increases down the crown. Each main branch splits into smaller log branches and upright
 * foliage shoots, with leaf bridges connecting stepped paths. The crown-size setter subtracts three blocks
 * from the supplied size. TreeType supplies materials and dimensions before generation into TreeCanvas.
 */
public class TreeQuercusNigra extends TreeGenerator {

    protected BlockState trunkLog;

    private float branchLengthening = 0.05f;
    private float shortestBranch = 2.1f;

    private float lowestInterbranch = .2f;
    private float interbranchLengthing = .2f;
    private float leafyLogFrequency = .2f;

    public TreeQuercusNigra() {

        super();
        this.crownSize = 20;
        this.trunkSize = 5;

    }

    public TreeQuercusNigra(TreeQuercusNigra model) {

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

            this.placeLogBlock(world, new BlockPos(x, y + i, z), this.logBlock, this.generateFlag);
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

            if (!this.placeLogBlock(world, pos.above(crownLocation + trunkSize), this.logBlock, this.generateFlag)) {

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

        float height = (float) crownSize - 1f;

        double topLeafhorizontalDirection = rand.nextFloat() * Math.PI * 2.0;
        for (int topBranch = 0; topBranch < 2; topBranch++) {

            float ascent = 1.0f + rand.nextFloat() * 1.0f;

            float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize - height);
            BlockPos branchStart = pos.above(trunkSize + (int) height - 1);
            TreeBranch branch = new TreeBranch(topLeafhorizontalDirection, ascent, branchLength, 1, branchStart);

            makeLeafBranch(branch, world, rand);

            topLeafhorizontalDirection += 1.5f + rand.nextFloat();
        }

        double horizontalDirection = rand.nextFloat() * Math.PI * 2.0;
        int placedBranches = 0;
        while (height > 0) {

            float ascent = height / (float) crownSize + rand.nextFloat() * 0.3f;

            float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize - height);
            BlockPos branchStart = pos.above(trunkSize + (int) height - 1);
            TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength, 0, branchStart);

            makeLogBranch(branch, world, rand);

            horizontalDirection += 1.5f + rand.nextFloat();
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

        float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize) * 1.3f;
        branchLength *= 1.1;
        return branchLength * branchLength / 16f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = this.shortestBranch + this.branchLengthening * ((float) crownSize) * 1.5f;
        branchLength *= 1.5;
        int extension = (int) Math.ceil(branchLength);
        return extension;
    }

    public TreeGenerator setCrownSize(int size) {

        this.crownSize = size - 3;
        return this;

    }

    private void makeLogBranch(TreeBranch branch, TreeCanvas world, Random rand) {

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
        }

        while (leafConnections.notDone()) {
            this.placeLeavesBlock(world, leafConnections.movedOrthogonally(), this.leavesBlock, this.generateFlag);
        }

        if (branch.stage == 0) {

            {
                double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.5f;
                float leftAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
                float leftLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(leftBranch, world, rand);
            }
            {
                double rightDirection = branch.initialHorizontal - 1f + rand.nextFloat() * 0.5f;
                float rightAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
                float rightLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(rightBranch, world, rand);
            }

            {
                double upDirection = branch.initialHorizontal - .25f + rand.nextFloat() * 0.5f;
                float upAscent = 3.0f + rand.nextFloat() * 2f;
                float upLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch upBranch = new TreeBranch(upDirection, upAscent, upLength, branch.stage + 1, branch.location());
                makeLeafBranch(upBranch, world, rand);
            }
        }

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
                double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.5f;
                float leftAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
                float leftLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(leftBranch, world, rand);
            }
            {
                double rightDirection = branch.initialHorizontal - 1f + rand.nextFloat() * 0.5f;
                float rightAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
                float rightLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
                makeLeafyLogBranch(rightBranch, world, rand);
            }

            {
                double upDirection = branch.initialHorizontal - .25f + rand.nextFloat() * 0.5f;
                float upAscent = 3.0f + rand.nextFloat() * 2f;
                float upLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch upBranch = new TreeBranch(upDirection, upAscent, upLength, branch.stage + 1, branch.location());
                makeLeafBranch(upBranch, world, rand);
            }
        }

        if (branch.stage == 2) {

            {
                double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.5f;
                float leftAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.4f;
                float leftLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
                makeLeafBranch(leftBranch, world, rand);
            }
            {
                double rightDirection = branch.initialHorizontal - 1f + rand.nextFloat() * 0.5f;
                float rightAscent = branch.initialVertical - 0.4f + rand.nextFloat() * 0.4f;
                float rightLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
                makeLeafBranch(rightBranch, world, rand);
            }

            {
                double upDirection = branch.initialHorizontal - .25f + rand.nextFloat() * 0.5f;
                float upAscent = 3.0f + rand.nextFloat() * 2f;
                float upLength = branch.initialLength * (.5f + rand.nextFloat() * 0.2f);
                TreeBranch upBranch = new TreeBranch(upDirection, upAscent, upLength, branch.stage + 1, branch.location());
                makeLeafBranch(upBranch, world, rand);
            }
        }
    }

    private void makeLeafBranch(TreeBranch branch, TreeCanvas world, Random rand) {

        while (branch.notDone()) {
            BlockPos place = branch.moved();

            if (!this.placeLeavesBlock(world, place, this.leavesBlock, this.generateFlag)) {
                return;
            }

            this.placeLeavesBlock(world, place.above(), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, place.east(), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, place.west(), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, place.north(), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, place.south(), this.leavesBlock, this.generateFlag);

        }
    }

    @Override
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

    @Override
    public void buildLeaves(TreeCanvas world, int x, int y, int z) {

        if (!this.noLeaves) {
            this.placeLeavesBlock(world, new BlockPos(x, y, z), this.leavesBlock, this.generateFlag);
        }
    }

}
