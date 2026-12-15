package com.whichonespink.rtg.decoration.feature.tree.species.pinus;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * A broken pine stem with a tapered top and scattered remnants of branch whorls.
 */
public final class TreePinusPonderosaSnag extends TreeGenerator {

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
        int shoulder = Math.max(3, height - 3 - random.nextInt(3));
        for (int column = 0; column < 4; column++) {
            BlockPos base = origin.offset(column % 2, 0, column / 2);
            int columnHeight = height;
            if (column != tallest) {
                columnHeight = shoulder - random.nextInt(2);
            }

            canvas.putRoot(base.below(), logBlock);
            for (int y = 0; y < columnHeight; y++) {
                canvas.put(base.above(y), logBlock);
            }
        }

        int firstBranch = Math.min(height - 3, Math.max(2, trunkSize));
        int phase = random.nextInt(4);
        for (int y = firstBranch; y < height - 1; y += 2 + random.nextInt(2)) {
            int limbs = 2 + random.nextInt(2);
            for (int i = 0; i < limbs; i++) {
                Direction direction = Direction.from2DDataValue((phase + i) % 4);
                BlockPos tip = origin.offset(tallest % 2, y, tallest / 2);
                BlockState branch = branchBlock;
                if (branch.hasProperty(RotatedPillarBlock.AXIS)) {
                    branch = branch.setValue(RotatedPillarBlock.AXIS, direction.getAxis());
                }

                int length = 1 + random.nextInt(2);
                for (int step = 0; step < length; step++) {
                    tip = tip.relative(direction);
                    canvas.put(tip, branch);
                }
            }

            phase = (phase + 1 + random.nextInt(3)) % 4;
        }

        return true;
    }
}
