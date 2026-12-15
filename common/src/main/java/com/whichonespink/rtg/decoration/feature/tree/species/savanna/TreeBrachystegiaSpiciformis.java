package com.whichonespink.rtg.decoration.feature.tree.species.savanna;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreeBrachystegiaSpiciformis extends SavannaTreeShape {

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        if (!isGroundValid(world, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int fork = Math.max(3, Math.min(height - 4, trunkSize));
        BlockPos split = origin.offset(random.nextInt(3) - 1, fork, random.nextInt(3) - 1);
        limb(world, origin, split, 0);
        limb(world, split, origin.above(height - 1), 0);
        crown(world, origin.above(height - 1), 3, 3);
        double rotation = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < 5; i++) {
            double angle = rotation + i * Math.PI * 2 / 5;
            int reach = Math.clamp(height / 3, 3, 6);
            BlockPos tip = origin.offset((int) Math.round(Math.cos(angle) * reach), height - 3 - random.nextInt(3),
                (int) Math.round(Math.sin(angle) * reach));
            limb(world, split, tip, 0);
            crown(world, tip, 3, 2);
        }

        return true;
    }
}
