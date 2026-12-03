package com.whichonespink.rtg.decoration.feature.tree.species.pinus;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeWorldAccess;

/**
 * Builds a tall pine with a long exposed trunk and layered foliage near the top.
 * The sum of trunk and crown sizes is a scale input. The generated height is randomly chosen from
 * twice that sum to just below four times it, rather than using the supplied height directly.
 *
 * <p>The generator checks clearance along the trunk and upper crown before drawing. It also checks
 * the shared soil rule beneath the origin. TreeType gives this species extra vertical canvas space,
 * and the caller performs final validation before writing the buffered blocks.
 */
public class TreePinusMonticola extends TreeGenerator {

    protected BlockState trunkLog;

    private int height;

    public TreePinusMonticola() {

        super();
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        if (!this.isGroundValid(world, pos)) {
            return false;
        }

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        this.trunkLog = this.getTrunkLog(this.logBlock);

        this.height = this.trunkSize + this.crownSize;

        int l = rand.nextInt(this.height * 2) + this.height * 2;
        int superhigh = this.height + rand.nextInt(this.height);
        int j1 = l - superhigh;
        int k1 = 2 + rand.nextInt(2);
        boolean flag = true;

        if (world.safe(new BlockPos(x, y + l + 1, z))) {
            int i2;
            int l3;

            for (int l1 = y; l1 <= y + 1 + l && flag; ++l1) {
                boolean flag1 = true;

                if (l1 - y < superhigh) {
                    l3 = 0;
                }
                else {
                    l3 = k1;
                }

                for (i2 = x - l3; i2 <= x + l3 && flag; ++i2) {
                    for (int j2 = z - l3; j2 <= z + l3 && flag; ++j2) {
                        if (world.safe(new BlockPos(i2, l1, j2))) {
                            BlockPos pos2 = new BlockPos(i2, l1, j2);
                            flag = TreeWorldAccess.replaceable(world.getBlockState(pos2));
                        }
                        else {
                            flag = false;
                        }
                    }
                }
            }

            if (!flag) {
                return false;
            }
            else {
                BlockPos pos3 = new BlockPos(x, y - 1, z);
                BlockState block1 = world.getBlockState(pos3);

                boolean isSoil = TreeWorldAccess.soil(block1);
                if (isSoil) {
                    l3 = rand.nextInt(2);
                    i2 = 1;
                    byte b0 = 0;
                    int k2;
                    int i4;

                    for (i4 = 0; i4 <= j1; ++i4) {
                        k2 = y + l - i4;

                        for (int l2 = x - l3; l2 <= x + l3; ++l2) {
                            int i3 = l2 - x;

                            for (int j3 = z - l3; j3 <= z + l3; ++j3) {
                                int k3 = j3 - z;
                                BlockPos pos5 = new BlockPos(l2, k2, j3);

                                if ((Math.abs(i3) != l3 || Math.abs(k3) != l3 || l3 <= 0)
                                    && TreeWorldAccess.replaceable(world.getBlockState(pos5))) {
                                    if (!this.noLeaves) {
                                        this.placeLeavesBlock(world, new BlockPos(l2, k2, j3), this.leavesBlock, this.generateFlag);
                                    }
                                }
                            }
                        }

                        if (l3 >= i2) {
                            l3 = b0;
                            b0 = 1;
                            ++i2;

                            if (i2 > k1) {
                                i2 = k1;
                            }
                        }
                        else {
                            ++l3;
                        }
                    }

                    i4 = rand.nextInt(3);

                    for (k2 = 0; k2 < l - i4; ++k2) {
                        this.placeLogBlock(world, new BlockPos(x, y + k2, z), this.logBlock, this.generateFlag);
                    }

                    if (this.height > 4) {
                        buildTrunk(world, rand, x, y, z);
                    }

                    return true;
                }
                else {
                    return false;
                }
            }
        }
        else {
            return false;
        }
    }

    @Override
    public void buildTrunk(TreeCanvas world, Random rand, int x, int y, int z) {

        int[] pos = new int[]{0, 0, 1, 0, 0, 1, -1, 0, 0, -1};
        int sh;
        Block b;
        for (int t = 0; t < (pos.length / 2); t++) {
            sh = rand.nextInt(4) + y - 2;
            while (sh > y - 1) {
                if (world.getBlockState(new BlockPos(x + pos[t * 2], sh, z + pos[t * 2 + 1])) == Blocks.GRASS_BLOCK.defaultBlockState()) {
                    break;
                }

                this.placeTrunkBlock(world, new BlockPos(x + pos[t * 2], sh, z + pos[t * 2 + 1]), this.generateFlag);
                sh--;
            }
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

            BlockState blockState = world.getBlockState(new BlockPos(x, y, z));
            this.placeLeavesBlock(world, new BlockPos(x, y, z), this.leavesBlock, this.generateFlag);
        }
    }
}
