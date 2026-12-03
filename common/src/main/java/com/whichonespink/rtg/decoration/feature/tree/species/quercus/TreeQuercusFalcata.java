package com.whichonespink.rtg.decoration.feature.tree.species.quercus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeBranch;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the medium oak form with a central stem and a crown of forked branches and leaf clusters.
 *
 * <p>Branches become longer towards the lower crown. Short branches end in a leaf cluster, while longer ones
 * split into two smaller branches. The crown-size setter reserves two blocks from the supplied size.
 * TreeBranch provides the branch paths, and TreeCanvas buffers the resulting geometry.
 */
public class TreeQuercusFalcata extends TreeGenerator {

    public TreeQuercusFalcata() {

        this.trunkReserve = 2;
    }

    private float interbranch = .4f;
    private final float additionalBranchLength = 1.5f;

    public TreeGenerator setCrownSize(int size) {

        this.crownSize = size - 2;
        return this;

    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        ArrayList<BlockPos> leafList = new ArrayList<>(30 * crownSize);

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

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
        }

        buildTrunk(world, rand, x + 1, y, z);
        buildTrunk(world, rand, x - 1, y, z);
        buildTrunk(world, rand, x, y, z + 1);
        buildTrunk(world, rand, x, y, z - 1);

        for (int crownLocation = 0; crownLocation < crownSize; crownLocation++) {
            this.placeLogBlock(world, pos.above(crownLocation + trunkSize - 1), this.logBlock, this.generateFlag);
        }

        this.placeLeavesBlob(world, pos.above(crownSize + trunkSize - 1), leafList);

        float height = (float) crownSize;
        double horizontalDirection = rand.nextFloat() * Math.PI * 2.0;
        int placedBranches = 0;
        while (height > 0) {

            float ascent = 1.5f * height / crownSize - 0.2f + rand.nextFloat() * 0.4f;

            float branchLength = (float) (crownSize - height) / 4.0f;
            branchLength += this.additionalBranchLength;
            branchLength = branchLength - 0.5f + rand.nextFloat();
            if (branchLength > 2) {
                BlockPos branchStart = pos.above(trunkSize + (int) height - 1);
                if (branchLength < 3) {
                    TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength, 0, branchStart);
                    makeLogBranch(branch, world, rand, leafList);
                }
                else {
                    TreeBranch branch = new TreeBranch(horizontalDirection, ascent, branchLength * 0.7f, 0, branchStart);
                    makeBifurcatingBranch(branch, world, rand, leafList);
                }
            }

            horizontalDirection += 1.4f + rand.nextFloat();

            float branchDrop = interbranch;
            height -= (branchDrop) * (1f + rand.nextFloat());
            placedBranches++;

        }

        return true;
    }

    @Override
    public float estimatedSize() {

        float branchLength = (float) (crownSize) / 4.0f + additionalBranchLength + 1f;
        return branchLength * branchLength / 20f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = (float) (crownSize) / 4.0f + additionalBranchLength + 4.5f;
        int extension = (int) Math.ceil(branchLength);
        return extension;
    }

    public void buildTrunk(TreeCanvas world, Random rand, int x, int y, int z) {

        int h = (int) Math.floor(this.trunkSize / 4f);
        h = h - 3 + rand.nextInt(4);
        if (h <= 0) {
            return;
        }

        for (int i = -1; i < h; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y + i, z), this.generateFlag);
        }
    }

    private void makeLogBranch(TreeBranch branch, TreeCanvas world, Random rand, ArrayList<BlockPos> leafList) {

        while (branch.notDone()) {
            BlockPos oldLocation = branch.location();
            BlockPos location = branch.moved();
            if (!placeLogBlock(world, location, this.branchBlock, this.generateFlag)) {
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
        }

        placeLeavesBlob(world, branch.branchLocation.location(), leafList);
    }

    private void makeBifurcatingBranch(TreeBranch branch, TreeCanvas world, Random rand, ArrayList<BlockPos> leafList) {

        while (branch.notDone()) {
            BlockPos oldLocation = branch.location();
            BlockPos location = branch.moved();
            if (!placeLogBlock(world, location, this.branchBlock, this.generateFlag)) {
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
        }

        {
            double leftDirection = branch.initialHorizontal + 0.5f + rand.nextFloat() * 0.5f;
            float leftAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
            float leftLength = branch.initialLength * (.6f + rand.nextFloat() * 0.2f);
            TreeBranch leftBranch = new TreeBranch(leftDirection, leftAscent, leftLength, branch.stage + 1, branch.location());
            makeLogBranch(leftBranch, world, rand, leafList);
        }
        {
            double rightDirection = branch.initialHorizontal - 1f + rand.nextFloat() * 0.5f;
            float rightAscent = branch.initialVertical - 0.2f + rand.nextFloat() * 0.4f;
            float rightLength = branch.initialLength * (.6f + rand.nextFloat() * 0.2f);
            TreeBranch rightBranch = new TreeBranch(rightDirection, rightAscent, rightLength, branch.stage + 1, branch.location());
            makeLogBranch(rightBranch, world, rand, leafList);
        }
    }

    private void placeLeavesBlob(TreeCanvas world, BlockPos center, ArrayList<BlockPos> leafList) {

        for (int dy = 0; dy < 2; dy++) {
            for (int dz = -2; dz < 3; dz++) {
                for (int dx = -2; dx < 3; dx++) {
                    if (dz * dz + dx * dx == 8) {
                        continue;
                    }

                    recordLeaf(new BlockPos(center.getX() + dx, center.getY() + dy, center.getZ() + dz), leafList);
                }
            }
        }

        BlockPos topCenter = center.above(2);
        recordLeaf(topCenter, leafList);
        recordLeaf(topCenter.east(), leafList);
        recordLeaf(topCenter.west(), leafList);
        recordLeaf(topCenter.north(), leafList);
        recordLeaf(topCenter.south(), leafList);

        placeLeaves(world, leafList);
    }

    private void recordLeaf(BlockPos recorded, ArrayList<BlockPos> leafList) {

        leafList.add(recorded);
    }

    private void placeLeaves(TreeCanvas world, ArrayList<BlockPos> leafList) {

        for (BlockPos pos : leafList) {
            this.placeLeavesBlock(world, pos, leavesBlock, generateFlag);
        }

        leafList.clear();
    }
}
