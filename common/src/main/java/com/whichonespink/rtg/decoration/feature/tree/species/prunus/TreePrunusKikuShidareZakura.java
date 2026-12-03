package com.whichonespink.rtg.decoration.feature.tree.species.prunus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the weeping Kiku-shidare-zakura cherry with arched limbs and hanging foliage sprays.
 * Short descending wooden tips support the outer sprays, while foliage around the arches joins
 * them to the upper crown.
 *
 * <p>PrunusTree supplies connected limbs and tuft geometry. Leaf-distance trimming removes unsupported
 * ends instead of making the hanging leaves persistent. The caller commits the resulting canvas.
 */
public final class TreePrunusKikuShidareZakura extends PrunusTree {

    @Override
    public boolean generate(TreeCanvas canvas, Random random, BlockPos origin) {

        if (!isGroundValid(canvas, origin)) {
            return false;
        }

        int height = trunkSize + crownSize;
        int fork = Math.min(height - 4, Math.max(2, trunkSize));
        canvas.putRoot(origin.below(), logBlock);
        BlockPos top = origin.above(fork);
        limb(canvas, origin, top);
        double phase = random.nextDouble() * Math.PI * 2;
        int count = 5 + random.nextInt(3);
        double reach = height * .48;
        for (int i = 0; i < count; i++) {
            double angle = phase + i * Math.PI * 2 / count + (random.nextDouble() - .5) * .3;
            double length = reach * (.8 + random.nextDouble() * .35);
            BlockPos arch = point(origin, angle, length * .5, height - 3);
            BlockPos end = point(origin, angle, length, Math.max(fork, height - 4));
            limb(canvas, top, arch);
            limb(canvas, arch, end);
            tuft(canvas, arch, 2, 1, 2, random);
            tuft(canvas, lerp(arch, end, .65), 2, 1, 2, random);

            // Separate drooping sprays, supported by short descending wooden tips.
            for (int side = -1; side <= 1; side += 2) {
                BlockPos shoulder = end.offset((int) Math.round(Math.cos(angle + side) * 1.4), 0, (int) Math.round(Math.sin(angle + side) * 1.4));
                limb(canvas, end, shoulder);
                int drop = Math.min(5, Math.max(2, shoulder.getY() - origin.getY() - 1 - random.nextInt(3)));
                limb(canvas, shoulder, shoulder.below(Math.max(1, drop - 3)));
                for (int d = 0; d <= drop; d++) {
                    tuft(canvas, shoulder.below(d), d == drop ? 0 : 1, 0, d == drop ? 0 : 1, random);
                }
            }
        }

        tuft(canvas, top.above(), 2, 1, 2, random);

        canvas.trimUnsupportedLeaves();
        return true;
    }
}
