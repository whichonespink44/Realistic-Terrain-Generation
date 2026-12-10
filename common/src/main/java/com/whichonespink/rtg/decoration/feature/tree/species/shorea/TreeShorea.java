package com.whichonespink.rtg.decoration.feature.tree.species.shorea;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreeShorea extends TreeGenerator {

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        int height = trunkSize + crownSize;
        int width = height >= 22 ? 2 : 1;
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                if (!isGroundValid(world, origin.offset(x, 0, z))) {
                    return false;
                }
            }
        }

        int fork = Math.clamp(trunkSize, 4, height - 5);
        BlockPos split = origin.above(fork);
        for (int y = 0; y <= fork; y++) {
            for (int x = 0; x < width; x++) {
                for (int z = 0; z < width; z++) {
                    world.put(origin.offset(x, y, z), logBlock);
                }
            }
        }

        double rotation = random.nextDouble() * Math.PI * 2;
        int branches = 5 + random.nextInt(3);
        for (int i = 0; i < branches; i++) {
            double angle = rotation + i * Math.PI * 2 / branches + (random.nextDouble() - .5) * .5;
            int reach = Math.clamp(height / 4, 3, 7) + random.nextInt(2);
            int top = height - 3 - random.nextInt(Math.max(2, (height - fork) / 2));
            BlockPos elbow = origin.offset((int) Math.round(Math.cos(angle) * reach * .45),
                fork + (top - fork) / 2, (int) Math.round(Math.sin(angle) * reach * .45));
            BlockPos tip = origin.offset((int) Math.round(Math.cos(angle) * reach), top,
                (int) Math.round(Math.sin(angle) * reach));
            limb(world, split, elbow);
            limb(world, elbow, tip);
            crown(world, tip, 3 + random.nextInt(2), 2);
            BlockPos twig = tip.offset((int) Math.round(Math.cos(angle + 1.2) * 2), -1,
                (int) Math.round(Math.sin(angle + 1.2) * 2));
            limb(world, tip, twig);
            crown(world, twig, 2, 2);
        }

        BlockPos top = origin.offset(random.nextInt(3) - 1, height - 2, random.nextInt(3) - 1);
        limb(world, split, top);
        crown(world, top, 3, 2);
        return true;
    }

    private void limb(TreeCanvas world, BlockPos start, BlockPos end) {

        int dx = end.getX() - start.getX();
        int dy = end.getY() - start.getY();
        int dz = end.getZ() - start.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2 + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            world.put(start.offset((int) Math.round(dx * t), (int) Math.round(dy * t),
                (int) Math.round(dz * t)), logBlock);
        }
    }

    private void crown(TreeCanvas world, BlockPos centre, int radius, int depth) {

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -depth; y <= depth; y++) {
                    double distance = (x * x + z * z) / (double) (radius * radius)
                        + y * y / (double) (depth * depth);
                    BlockPos pos = centre.offset(x, y, z);
                    if (distance <= 1.05 && !world.getBlockState(pos).is(logBlock.getBlock())) {
                        world.put(pos, leavesBlock);
                    }
                }
            }
        }
    }
}
