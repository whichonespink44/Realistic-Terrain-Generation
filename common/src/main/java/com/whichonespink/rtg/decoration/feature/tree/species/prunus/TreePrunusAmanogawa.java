package com.whichonespink.rtg.decoration.feature.tree.species.prunus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Builds the narrow, upright Amanogawa cherry around a central stem.
 * Mostly vertical side leaders stay close to the trunk, with small foliage tufts spaced along their
 * length rather than a broad spreading crown.
 *
 * <p>PrunusTree supplies connected limbs and tuft geometry. Unsupported leaves are trimmed from
 * the buffer, and world placement remains the caller's responsibility.
 */
public final class TreePrunusAmanogawa extends PrunusTree {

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
        limb(canvas, top, origin.above(height - 2));
        int count = 3 + random.nextInt(2);
        double reach = Math.max(1, Math.min(3, height * .12));
        for (int i = 0; i < count; i++) {
            double angle = phase + i * Math.PI * 2 / count;
            BlockPos start = origin.above(Math.min(height - 4, Math.max(2, fork - 1 + i)));

            // Start on the central stem, then draw a slender, mostly vertical leader.
            BlockPos end = point(origin, angle, reach, height - 3 - random.nextInt(3));
            limb(canvas, start, end);
            for (int y = start.getY() + 1; y <= end.getY(); y += 2) {
                double t = (y - start.getY()) / (double) Math.max(1, end.getY() - start.getY());
                tuft(canvas, lerp(start, end, t), 1, 1, 1, random);
            }

            tuft(canvas, end.above(), 1, 1, 1, random);
        }

        tuft(canvas, origin.above(height - 2), 1, 1, 1, random);

        canvas.trimUnsupportedLeaves();
        return true;
    }
}
