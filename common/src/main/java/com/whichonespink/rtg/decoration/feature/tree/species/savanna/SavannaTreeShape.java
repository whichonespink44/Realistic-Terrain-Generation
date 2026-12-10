package com.whichonespink.rtg.decoration.feature.tree.species.savanna;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

abstract class SavannaTreeShape extends TreeGenerator {

    protected void limb(TreeCanvas world, BlockPos start, BlockPos end, int radius) {

        int dx = end.getX() - start.getX();
        int dy = end.getY() - start.getY();
        int dz = end.getZ() - start.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2 + 1;
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            BlockPos p = start.offset((int) Math.round(dx * t), (int) Math.round(dy * t), (int) Math.round(dz * t));
            int r = i < steps / 2 ? radius : 0;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    world.put(p.offset(x, 0, z), logBlock);
                }
            }
        }
    }

    protected void crown(TreeCanvas world, BlockPos centre, int radius, int depth) {

        if (noLeaves) {
            return;
        }

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                for (int y = -depth; y <= depth; y++) {
                    double distance = (x * x + z * z) / (double) (radius * radius) + y * y / (double) (depth * depth);
                    if (distance <= 1.08) {
                        BlockPos p = centre.offset(x, y, z);
                        BlockState old = world.getBlockState(p);
                        if (!old.is(logBlock.getBlock())) {
                            world.put(p, leavesBlock);
                        }
                    }
                }
            }
        }
    }
}
