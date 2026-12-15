package com.whichonespink.rtg.decoration.feature.tree.species.betula;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * A leafless, broken birch trunk with an uneven top and short surviving limb stubs.
 */
public final class TreeBetulaPendulaSnag extends TreeGenerator {

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                if (!isGroundValid(canvas, origin.offset(x, 0, z))) {
                    return false;
                }
            }
        }

        int height = trunkSize + crownSize;
        int tallest = random.nextInt(4);
        for (int column = 0; column < 4; column++) {
            BlockPos base = origin.offset(column % 2, 0, column / 2);
            int columnHeight = height;
            if (column != tallest) {
                columnHeight -= 1 + random.nextInt(3);
            }

            canvas.putRoot(base.below(), logBlock);
            for (int y = 0; y < columnHeight; y++) {
                canvas.put(base.above(y), logBlock);
            }
        }

        int firstBranch = Math.min(height - 4, Math.max(3, trunkSize));
        int phase = random.nextInt(4);
        for (int i = 0; i < 3; i++) {
            Direction direction = Direction.from2DDataValue((phase + i) % 4);
            int y = firstBranch + random.nextInt(Math.max(1, height - 3 - firstBranch));
            int x = direction == Direction.EAST ? 1 : 0;
            int z = direction == Direction.SOUTH ? 1 : 0;
            BlockPos tip = origin.offset(x, y, z);
            BlockState branch = branchBlock;
            if (branch.hasProperty(RotatedPillarBlock.AXIS)) {
                branch = branch.setValue(RotatedPillarBlock.AXIS, direction.getAxis());
            }

            int length = 1 + random.nextInt(3);
            for (int step = 0; step < length; step++) {
                tip = tip.relative(direction);
                canvas.put(tip, branch);
            }
        }

        return true;
    }
}
