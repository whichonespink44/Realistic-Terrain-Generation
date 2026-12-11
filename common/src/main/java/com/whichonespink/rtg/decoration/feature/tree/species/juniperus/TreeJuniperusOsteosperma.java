package com.whichonespink.rtg.decoration.feature.tree.species.juniperus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreeJuniperusOsteosperma extends TreeGenerator {

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int forkHeight = Math.clamp(trunkSize, 2, height - 3);
        double rotation = random.nextDouble() * Math.PI * 2;
        int leanX = (int) Math.round(Math.cos(rotation));
        int leanZ = (int) Math.round(Math.sin(rotation));
        BlockPos bend = origin.offset(leanX, Math.max(1, forkHeight / 2), leanZ);
        BlockPos fork = origin.offset(leanX, forkHeight, leanZ * 2);
        limb(canvas, origin, bend);
        limb(canvas, bend, fork);
        int branches = 3 + random.nextInt(3);
        for (int i = 0; i < branches; i++) {
            double angle = rotation + i * Math.PI * 2 / branches + random.nextDouble() * .5;
            int reach = Math.clamp(height / 3, 2, 5) + random.nextInt(2);
            BlockPos elbow = fork.offset((int) Math.round(Math.cos(angle) * reach), 0,
                (int) Math.round(Math.sin(angle) * reach));
            int rise = Math.max(1, height - forkHeight - 2 - random.nextInt(3));
            BlockPos tip = elbow.offset(leanX, rise, leanZ);
            limb(canvas, fork, elbow);
            limb(canvas, elbow, tip);
            if (i != branches - 1 || random.nextInt(4) != 0) {
                crown(canvas, tip, 2 + random.nextInt(2));
            }
        }

        return true;
    }

    private void limb(TreeCanvas canvas, BlockPos start, BlockPos end) {

        int dx = end.getX() - start.getX();
        int dy = end.getY() - start.getY();
        int dz = end.getZ() - start.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2 + 1;
        for (int i = 0; i <= steps; i++) {
            double fraction = (double) i / steps;
            canvas.put(start.offset((int) Math.round(dx * fraction), (int) Math.round(dy * fraction),
                (int) Math.round(dz * fraction)), logBlock);
        }
    }

    private void crown(TreeCanvas canvas, BlockPos centre, int radius) {

        if (noLeaves) {
            return;
        }

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -1; y <= 2; y++) {
                    double distance = (x * x + z * z) / (double) (radius * radius) + y * y / 4.0;
                    if (distance <= 1.1 && !canvas.getBlockState(centre.offset(x, y, z)).is(logBlock.getBlock())) {
                        canvas.put(centre.offset(x, y, z), leavesBlock);
                    }
                }
            }
        }
    }
}
