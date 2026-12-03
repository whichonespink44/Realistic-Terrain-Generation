package com.whichonespink.rtg.decoration.feature.tree.species.picea;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeMaterials;

/**
 * Builds a Sitka spruce with irregular branch groups that shorten towards the crown tip.
 * Branches carry ragged leaf clusters, with extra foliage around the central stem. Direction choices
 * discourage repeated branches on the same side.
 *
 * <p>Crown size drives the branch loop, but a branch group can advance that loop an extra step, so
 * it isn't an exact count of vertical layers. TreeType supplies materials and dimensions, and the
 * caller validates and commits the resulting TreeCanvas.
 */
public class TreePiceaSitchensis extends TreeGenerator {

    public TreePiceaSitchensis() {

        super();

        this.setLogBlock(Blocks.SPRUCE_LOG.defaultBlockState());
        this.setLeavesBlock(Blocks.SPRUCE_LEAVES.defaultBlockState());
        this.setBranchBlock(new TreeMaterials.Picker().spruce.branches);
        this.trunkSize = 8;
        this.crownSize = 10;
        this.setNoLeaves(false);
    }

    public float estimatedSize() {

        float branchLength = (crownSize / 4) + 1;
        return branchLength * branchLength / 30f;
    }

    @Override
    public int furthestLikelyExtension() {

        float branchLength = (crownSize / 4) + 1;
        float extension = 2f;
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

        int i;
        for (i = 0; i < this.trunkSize; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y, z), this.generateFlag);
            y++;
        }

        int pX = 0;
        int pZ = 0;
        for (i = 0; i < this.crownSize; i++) {
            if (rand.nextInt(2) <= 0 && i < this.crownSize - 2) {
                int dX = -1 + rand.nextInt(3);
                int dZ = -1 + rand.nextInt(3);

                if (dX == 0 && dZ == 0) {
                    dX = -1 + rand.nextInt(3);
                    dZ = -1 + rand.nextInt(3);
                }

                if (pX != 0 && pX == dX && rand.nextInt(3) < 2) {
                    dX = -dX;
                }

                if (pZ != 0 && pZ == dZ && rand.nextInt(3) < 2) {
                    dZ = -dZ;
                }

                pX = dX;
                pZ = dZ;

                int leafSize = i < this.crownSize - 3 ? 2 : 1;

                int branchSize = (crownSize + 2 - i) / 4;
                branchSize = (crownSize - i - 3) / 3;
                if (branchSize < 0) {
                    branchSize = 0;
                }

                buildBranch(world, rand, x, y, z, dX, dZ, branchSize, leafSize);

                dX = -dX;
                dZ = -dZ;
                if ((dX == 0) || (dZ == 0)) {
                    if (dX == 0) {

                        buildBranch(world, rand, x, y, z, 1, dZ, branchSize, leafSize);
                        buildBranch(world, rand, x, y, z, -1, dZ, branchSize, leafSize);
                    }
                    else {

                        buildBranch(world, rand, x, y, z, dX, -1, branchSize, leafSize);
                        buildBranch(world, rand, x, y, z, dX, 1, branchSize, leafSize);
                    }

                }
                else {
                    buildBranch(world, rand, x, y, z, 0, dZ, branchSize, leafSize);
                    buildBranch(world, rand, x, y, z, dX, 0, branchSize, leafSize);
                }

                i++;
            }

            this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);

            if (i < this.crownSize - 2) {
                if (rand.nextBoolean()) {
                    buildLeaves(world, x, y, z + 1);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x, y, z - 1);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x + 1, y, z);
                }

                if (rand.nextBoolean()) {
                    buildLeaves(world, x - 1, y, z);
                }
            }

            y++;
        }

        buildLeaves(world, x, y - 1, z + 1);
        buildLeaves(world, x, y - 1, z - 1);
        buildLeaves(world, x + 1, y - 1, z);
        buildLeaves(world, x - 1, y - 1, z);
        buildLeaves(world, x, y, z);

        return true;
    }

    public void buildBranch(TreeCanvas world, Random rand, int x, int y, int z, int dX, int dZ, int logLength, int leaveSize) {

        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                for (int k = 0; k < 1; k++) {
                    int ragged = 0;
                    if (rand.nextInt(4) == 0) {
                        ragged = 1;
                    }

                    if (Math.abs(i) + Math.abs(j) + Math.abs(k) + ragged < leaveSize + 1) {
                        buildLeaves(world, x + i + (dX * logLength), y + k, z + j + (dZ * logLength));
                    }
                }
            }
        }

        buildLeaves(world, x + (dX * logLength), y + 1, z + (dZ * logLength));

        for (int m = 1; m <= logLength; m++) {
            this.placeLogBlock(world, new BlockPos(x + (dX * m), y, z + (dZ * m)), this.branchBlock, generateFlag);
            if (m > 1) {

                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        for (int k = 0; k < 1; k++) {
                            int ragged = 0;
                            if (rand.nextInt(4) == 0) {
                                ragged = 1;
                            }

                            if (Math.abs(i) + Math.abs(j) + Math.abs(k) + ragged < leaveSize + 1) {
                                buildLeaves(world, x + i + (dX * m), y + k, z + j + (dZ * m));
                            }
                        }
                    }
                }
            }
        }
    }

    public void buildLeaves(TreeCanvas world, int x, int y, int z) {

        if (!this.noLeaves) {

            this.placeLeavesBlock(world, new BlockPos(x, y, z), this.leavesBlock, this.generateFlag);
        }
    }
}
