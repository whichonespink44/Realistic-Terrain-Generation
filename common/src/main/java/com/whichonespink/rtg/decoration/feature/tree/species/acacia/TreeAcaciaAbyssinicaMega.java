package com.whichonespink.rtg.decoration.feature.tree.species.acacia;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Uses the Abyssinica trunk and branch layout with wider foliage caps.
 * Only the lower layer of each cap is enlarged. Branch generation, height handling and the central
 * log in each cap come from the same geometry as the parent tree.
 *
 * <p>The mega form doesn't independently increase trunk height or branch count. Those still follow
 * the dimensions supplied to TreeAcaciaAbyssinica.
 */
public class TreeAcaciaAbyssinicaMega extends TreeAcaciaAbyssinica {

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

            for (i = -4; i <= 4; i++) {
                for (j = -4; j <= 4; j++) {
                    if (Math.abs(i) + Math.abs(j) < 6) {
                        this.placeLeavesBlock(world, new BlockPos(x + i, y, z + j), this.leavesBlock, this.generateFlag);
                    }
                }
            }
        }

        this.placeLogBlock(world, new BlockPos(x, y, z), this.logBlock, this.generateFlag);
    }

}
