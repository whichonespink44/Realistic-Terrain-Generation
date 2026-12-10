package com.whichonespink.rtg.decoration.feature.tree.species.savanna;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

public final class TreeAdansoniaDigitata extends SavannaTreeShape {

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        int height = trunkSize + crownSize;
        int bole = Math.max(5, Math.min(height - 3, trunkSize));
        int width = Math.clamp(height / 7, 1, 3);
        for (int x = -width; x <= width; x++) {
            for (int z = -width; z <= width; z++) {
                if (x * x + z * z <= width * width + 1 && !isGroundValid(world, origin.offset(x, 0, z))) {
                    return false;
                }
            }
        }

        for (int y = 0; y <= bole; y++) {
            double radius = width + .35 - .65 * y / bole;
            for (int x = -width; x <= width; x++) {
                for (int z = -width; z <= width; z++) {
                    if (x * x + z * z <= radius * radius) {
                        world.put(origin.offset(x, y, z), logBlock);
                    }
                }
            }
        }

        int branches = 5 + random.nextInt(3);
        double rotation = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < branches; i++) {
            double angle = rotation + i * Math.PI * 2 / branches + random.nextDouble() * .3;
            int reach = Math.clamp(height / 3, 3, 8) + random.nextInt(2);
            BlockPos elbow = origin.offset((int) Math.round(Math.cos(angle) * reach * .5), bole + 1,
                (int) Math.round(Math.sin(angle) * reach * .5));
            BlockPos tip = origin.offset((int) Math.round(Math.cos(angle) * reach),
                Math.max(bole + 2, height - 2 + random.nextInt(3)), (int) Math.round(Math.sin(angle) * reach));
            limb(world, origin.above(bole - 2), elbow, 1);
            limb(world, elbow, tip, 0);
            crown(world, tip, 3, 2);
        }

        return true;
    }
}
