package com.whichonespink.rtg.decoration.feature.tree.species.prunus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the airy Accolade cherry with a low fork, spreading limbs and small foliage tufts.
 * The trunk can shift slightly to one side, and each main limb splits near its outer end to keep
 * the crown open.
 *
 * <p>PrunusTree supplies connected limbs and tuft geometry. The completed buffer has unsupported
 * leaves trimmed before the caller validates and commits it.
 */
public final class TreePrunusAccolade extends PrunusTree {

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int fork = Math.min(height - 4, Math.max(2, trunkSize));
        canvas.putRoot(origin.below(), logBlock);
        BlockPos top = origin.above(fork);
        if (random.nextBoolean()) {
            top = top.offset(random.nextBoolean() ? 1 : -1, 0, 0);
        }

        limb(canvas, origin, top);
        double phase = random.nextDouble() * Math.PI * 2;
        int count = 3 + random.nextInt(2);
        double reach = height * .46;
        for (int i = 0; i < count; i++) {
            double angle = phase + i * Math.PI * 2 / count + (random.nextDouble() - .5) * .4;
            double length = reach * (.8 + random.nextDouble() * .35);
            BlockPos start = lerp(origin, top, .7 + random.nextDouble() * .3);
            BlockPos elbow = point(origin, angle, length * .5, fork + Math.max(1, (height - fork) * .35));
            BlockPos end = point(origin, angle, length, height - 3 - random.nextInt(2));
            limb(canvas, start, elbow);
            limb(canvas, elbow, end);
            int radius = 1;
            tuft(canvas, end, radius, 1, radius, random);
            tuft(canvas, lerp(elbow, end, .5), radius, 1, radius, random);
            for (int side = -1; side <= 1; side += 2) {
                BlockPos split = lerp(elbow, end, .6);
                BlockPos tip = point(origin, angle + side * .38, length * .9, height - 2 - random.nextInt(3));
                limb(canvas, split, tip);
                tuft(canvas, tip, radius, 1, radius, random);

            }
        }

        canvas.trimUnsupportedLeaves();
        return true;
    }
}
