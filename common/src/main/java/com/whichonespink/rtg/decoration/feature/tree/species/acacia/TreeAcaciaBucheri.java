package com.whichonespink.rtg.decoration.feature.tree.species.acacia;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds a sparse acacia crown with a central stem and a few rising side branches.
 * Small two-layer foliage caps sit at the stem and branch tips. Side branches stop below the main
 * stem's top, and their directions vary between attempts.
 *
 * <p>Trunk and crown sizes both affect the geometry. TreeType supplies dimensions and materials,
 * and TreeCanvas buffers placement for the caller's final validation.
 */
public class TreeAcaciaBucheri extends TreeGenerator {

    public TreeAcaciaBucheri() {

        super();

        this.setLogBlock(Blocks.ACACIA_LOG.defaultBlockState());
        this.setLeavesBlock(Blocks.ACACIA_LEAVES.defaultBlockState());
        this.trunkSize = 10;
        this.lowestVariableTrunkProportion = 0.45f;
        this.trunkProportionVariability = 0.2f;
    }

    @Override
    public int furthestLikelyExtension() {

        return crownSize + 1;
    }

    @Override
    public float estimatedSize() {

        return (float) (furthestLikelyExtension() * furthestLikelyExtension()) / 32f;
    }

    @Override
    public boolean generate(TreeCanvas world, Random rand, BlockPos pos) {

        if (!this.isGroundValid(world, pos)) {
            return false;
        }

        int x = pos.getX();
        int y = pos.getY();
        int z = pos.getZ();

        for (int i = 0; i < trunkSize + crownSize; i++) {
            this.placeTrunkBlock(world, new BlockPos(x, y + i, z), this.generateFlag);
        }

        genLeaves(world, rand, x, y + trunkSize + crownSize, z);

        int sh, eh, dir;
        float xd, yd, c;

        dir = rand.nextInt(360);
        for (int a = 1 + rand.nextInt(2); a > -1; a--) {
            int belowTop = 1;
            sh = trunkSize + rand.nextInt(3);
            xd = (float) Math.cos(dir * Math.PI / 180f) * 2f;
            yd = (float) Math.sin(dir * Math.PI / 180f) * 2f;
            c = 1;

            while (sh < trunkSize + crownSize - belowTop) {
                this.placeLogBlock(world, new BlockPos(x + (int) (xd * c), y + sh, z + (int) (yd * c)), this.logBlock, this.generateFlag);
                sh++;
                c += 0.5f;
            }

            dir += 50 + rand.nextInt(172);
            genLeaves(world, rand, x + (int) (xd * c), y + sh, z + (int) (yd * c));
        }

        return true;
    }

    public void genLeaves(TreeCanvas world, Random rand, int x, int y, int z) {

        if (!this.noLeaves) {

            int i;
            int j;
            for (i = -1; i <= 1; i++) {
                for (j = -1; j <= 1; j++) {
                    this.placeLeavesBlock(world, new BlockPos(x + i, y + 1, z + j), this.leavesBlock, this.generateFlag);
                }
            }

            for (i = -2; i <= 2; i++) {
                for (j = -2; j <= 2; j++) {
                    if (Math.abs(i) + Math.abs(j) < 4) {
                        this.placeLeavesBlock(world, new BlockPos(x + i, y, z + j), this.leavesBlock, this.generateFlag);
                    }
                }
            }
        }

        this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);
    }
}
