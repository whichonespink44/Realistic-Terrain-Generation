package com.whichonespink.rtg.decoration.feature.tree.species.picea;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Builds a Colorado spruce with a broad lower crown, narrower upper crown and pointed tip.
 * Both crown sections use half the configured crown size rounded down, so that input isn't an
 * exact final height. Randomly omitted edge leaves soften the outline.
 *
 * <p>The extra foliage collar beneath the crown only applies to tagged leaves, excluding ice and
 * other custom foliage materials. All blocks
 * are buffered in TreeCanvas for the caller to validate and commit.
 */
public class TreePiceaPungens extends TreeGenerator {

    public TreePiceaPungens() {

        super();
    }

    public float estimatedSize() {

        float branchLength = 3f;
        return branchLength * branchLength / 16f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = 3f;
        float extension = 1f;
        return (int) (extension + branchLength);
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        if (!this.isGroundValid(world, pos)) {
            return false;
        }

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        int small = (int) Math.ceil((double) (this.crownSize / 2));
        int large = small;

        int i, j, k;
        for (i = 0; i < this.trunkSize; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y, z), this.generateFlag);
            y++;
        }

        for (i = 0; i < large; i++) {
            if (!this.noLeaves) {

                for (j = -2; j <= 2; j++) {
                    for (k = -2; k <= 2; k++) {
                        if (Math.abs(j) + Math.abs(k) != 4 && ((j > -2 && k > -2 && j < 2 && k < 2) || rand.nextInt(4) != 0)) {
                            this.placeLeavesBlock(world, new BlockPos(x + j, y, z + k), this.leavesBlock, this.generateFlag);
                        }
                    }
                }
            }

            this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);
            y++;
        }

        for (i = 0; i < small; i++) {
            if (!this.noLeaves) {

                for (j = -1; j <= 1; j++) {
                    for (k = -1; k <= 1; k++) {
                        if (Math.abs(j) + Math.abs(k) < 2 || (rand.nextInt(4) != 0)) {
                            this.placeLeavesBlock(world, new BlockPos(x + j, y, z + k), this.leavesBlock, this.generateFlag);
                        }
                    }
                }

                if (i == 0) {
                    this.placeLeavesBlock(world, new BlockPos(x + 1, y, z), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x - 1, y, z), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x, y, z + 1), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x, y, z - 1), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x + 2, y, z), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x - 2, y, z), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x, y, z + 2), this.leavesBlock, this.generateFlag);
                    this.placeLeavesBlock(world, new BlockPos(x, y, z - 2), this.leavesBlock, this.generateFlag);
                }
            }

            this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);
            y++;
        }

        this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);

        if (!this.noLeaves) {

            this.placeLeavesBlock(world, new BlockPos(x + 1, y, z), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, new BlockPos(x - 1, y, z), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, new BlockPos(x, y, z + 1), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, new BlockPos(x, y, z - 1), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, new BlockPos(x, y + 1, z), this.leavesBlock, this.generateFlag);
            this.placeLeavesBlock(world, new BlockPos(x, y + 2, z), this.leavesBlock, this.generateFlag);
        }

        // Taper the underside after the original crown so its random geometry stays unchanged.
        // Custom non-leaf materials do not receive this collar.
        if (!this.noLeaves && this.leavesBlock.is(BlockTags.LEAVES) && this.trunkSize >= 2) {
            BlockPos collar = pos.above(this.trunkSize - 1);
            Direction[] sides = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
            for (Direction side : sides) {
                BlockPos leaf = collar.relative(side);
                if (world.safe(leaf) && TreeWorldAccess.replaceable(world.getBlockState(leaf))) {
                    this.placeLeavesBlock(world, leaf, this.leavesBlock, this.generateFlag);
                }
            }

            BlockPos hanging = collar.relative(sides[rand.nextInt(sides.length)]).below();
            if (world.safe(hanging) && TreeWorldAccess.replaceable(world.getBlockState(hanging))
                && world.getBlockState(hanging.above()).is(this.leavesBlock.getBlock())) {
                this.placeLeavesBlock(world, hanging, this.leavesBlock, this.generateFlag);
            }
        }

        return true;
    }

    public void buildBranch(TreeCanvas world, Random rand, int x, int y, int z, int dX, int dZ, int logLength, int leaveSize) {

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

    public void buildLeaves(TreeCanvas world, int x, int y, int z) {

        if (!this.noLeaves) {

            this.placeLeavesBlock(world, new BlockPos(x, y, z), this.leavesBlock, this.generateFlag);
        }
    }
}
