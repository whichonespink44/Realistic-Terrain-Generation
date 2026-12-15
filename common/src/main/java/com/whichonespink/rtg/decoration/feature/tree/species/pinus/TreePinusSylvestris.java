package com.whichonespink.rtg.decoration.feature.tree.species.pinus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreePinusSylvestris extends TreeGenerator {

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        double wind = random.nextDouble() * Math.PI * 2;
        double windX = Math.cos(wind);
        double windZ = Math.sin(wind);
        int lean = Math.clamp(height / 4, 2, 4);
        int bendHeight = Math.max(2, trunkSize / 2);
        BlockPos bend = origin.offset(0, bendHeight, 0);
        BlockPos tip = origin.offset((int) Math.round(windX * lean), height - 2,
            (int) Math.round(windZ * lean));
        limb(canvas, origin, bend);
        limb(canvas, bend, tip);
        int branches = 3 + random.nextInt(3);
        for (int i = 0; i < branches; i++) {
            double fraction = .35 + .5 * i / Math.max(1, branches - 1);
            BlockPos start = bend.offset((int) Math.round((tip.getX() - bend.getX()) * fraction),
                (int) Math.round((tip.getY() - bend.getY()) * fraction),
                (int) Math.round((tip.getZ() - bend.getZ()) * fraction));
            double angle = wind + (random.nextDouble() - .5) * 2.4;
            int reach = 2 + random.nextInt(3);
            BlockPos elbow = start.offset((int) Math.round(Math.cos(angle) * reach), 0,
                (int) Math.round(Math.sin(angle) * reach));
            BlockPos end = elbow.above(1);
            limb(canvas, start, elbow);
            limb(canvas, elbow, end);
            if (i != 0 || random.nextInt(3) != 0) {
                crown(canvas, end, 2 + random.nextInt(2));
            }
        }

        crown(canvas, tip, 2);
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
                for (int y = -1; y <= 1; y++) {
                    double distance = (x * x + z * z) / (double) (radius * radius) + y * y * .6;
                    BlockPos position = centre.offset(x, y, z);
                    if (distance <= 1 && !canvas.getBlockState(position).is(logBlock.getBlock())) {
                        canvas.put(position, leavesBlock);
                    }
                }
            }
        }
    }
}
