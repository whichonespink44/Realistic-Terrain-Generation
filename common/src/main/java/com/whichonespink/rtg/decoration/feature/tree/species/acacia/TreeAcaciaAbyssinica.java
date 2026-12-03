package com.whichonespink.rtg.decoration.feature.tree.species.acacia;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a flat-topped acacia with a central trunk and rising branches spread around the crown.
 * Each branch ends in a shallow, two-layer foliage cap. Trunk size sets the bare lower section,
 * while crown size controls the upper stem, branch starting heights and branch count.
 *
 * <p>TreeType supplies the placement dimensions and materials. Geometry is written into TreeCanvas,
 * with final bounds and replacement checks left to the caller.
 */
public class TreeAcaciaAbyssinica extends TreeGenerator {

    public TreeAcaciaAbyssinica() {

        super();

        this.setLogBlock(Blocks.ACACIA_LOG.defaultBlockState());
        this.setLeavesBlock(Blocks.ACACIA_LEAVES.defaultBlockState());
        this.trunkSize = 12;
        this.lowestVariableTrunkProportion = 0.5f;
        this.trunkProportionVariability = 0.2f;

    }

    @Override
    public int furthestLikelyExtension() {

        return crownSize + 2;
    }

    @Override
    public float estimatedSize() {

        return (float) (furthestLikelyExtension() * furthestLikelyExtension()) / 16f;
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        if (!this.isGroundValid(world, pos)) {
            return false;
        }

        final int x = pos.getX();
        int y = pos.getY();
        final int z = pos.getZ();

        for (int i = 0; i < trunkSize + crownSize; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y + i, z), this.generateFlag);
        }

        genLeaves(world, rand, x, y + trunkSize + crownSize, z);

        int sh, eh, dir;
        float xd, yd, c;

        dir = rand.nextInt(360);
        int highestBranch = trunkSize;
        int branchCount = crownSize / 2 + rand.nextInt(crownSize - crownSize / 2);
        for (int a = branchCount; a > -1; a--) {
            sh = trunkSize + rand.nextInt(crownSize);
            highestBranch = Math.max(highestBranch, sh);
            dir += 100 + rand.nextInt(72);
            xd = (float) Math.cos(dir * Math.PI / 180f) * 2f;
            yd = (float) Math.sin(dir * Math.PI / 180f) * 2f;
            c = 1;

            while (sh < trunkSize + crownSize) {
                this.placeLogBlock(world, new BlockPos(x + (int) (xd * c), y + sh, z + (int) (yd * c)), this.logBlock, this.generateFlag);
                sh++;
                c += 0.5f;
            }

            genLeaves(world, rand, x + (int) (xd * c), y + sh, z + (int) (yd * c));
        }

        return true;
    }

    public void genLeaves(TreeCanvas world, Random rand, int x, int y, int z) {

        if (!this.noLeaves) {

            int i;
            int j;
            for (i = -2; i <= 2; i++) {
                for (j = -2; j <= 2; j++) {
                    if (Math.abs(i) + Math.abs(j) < 4) {
                        this.placeLeavesBlock(world, new BlockPos(x + i, y + 1, z + j), this.leavesBlock, this.generateFlag);
                    }
                }
            }

            for (i = -3; i <= 3; i++) {
                for (j = -3; j <= 3; j++) {
                    if (Math.abs(i) + Math.abs(j) < 5) {
                        this.placeLeavesBlock(world, new BlockPos(x + i, y, z + j), this.leavesBlock, this.generateFlag);
                    }
                }
            }
        }

        this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);
    }
}
