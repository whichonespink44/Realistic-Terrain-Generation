package com.whichonespink.rtg.decoration.feature.tree.species.savanna;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreeQualeaGrandiflora extends SavannaTreeShape {

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        if (!isGroundValid(world, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int fork = Math.max(3, Math.min(height - 3, trunkSize));
        int leanX = random.nextInt(3) - 1;
        int leanZ = random.nextInt(3) - 1;
        BlockPos bend = origin.offset(leanX, fork / 2, leanZ);
        BlockPos split = origin.offset(leanX * 2, fork, leanZ * 2);
        limb(world, origin, bend, 0);
        limb(world, bend, split, 0);
        double rotation = random.nextDouble() * Math.PI * 2;
        int count = 3 + random.nextInt(2);
        for (int i = 0; i < count; i++) {
            double angle = rotation + i * Math.PI * 2 / count;
            int reach = Math.clamp(height / 3, 2, 5);
            BlockPos elbow = split.offset((int) Math.round(Math.cos(angle) * reach), 1,
                (int) Math.round(Math.sin(angle) * reach));
            BlockPos tip = elbow.offset(random.nextInt(3) - 1, Math.max(2, height - fork - 2), random.nextInt(3) - 1);
            limb(world, split, elbow, 0);
            limb(world, elbow, tip, 0);
            crown(world, tip, 2 + random.nextInt(2), 2);
        }

        return true;
    }
}
