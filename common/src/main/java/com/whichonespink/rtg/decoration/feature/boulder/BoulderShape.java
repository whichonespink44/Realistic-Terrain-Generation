package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;

/**
 * Builds the ordered block offsets used by ordinary boulders.
 *
 * <p>Three small overlapping blobs use float distance checks and a randomly shifting centre. The list
 * retains duplicate positions from overlaps, preserving visitation order as well as random consumption.
 * Ground search, material selection and world writes belong to Boulders.
 *
 * The size-zero geometry is retained.
 */
public final class BoulderShape {

    public static List<BlockPos> create(Random random) {

        var blocks = new ArrayList<BlockPos>();
        int x = 0, y = 0, z = 0;
        for (int blob = 0; blob < 3; blob++) {
            int sx = random.nextInt(2), sy = random.nextInt(2), sz = random.nextInt(2);
            float radius = (sx + sy + sz) * .333F + .5F;
            for (int bx = x - sx; bx <= x + sx; bx++) {
                for (int bz = z - sz; bz <= z + sz; bz++) {
                    for (int by = y - sy; by <= y + sy; by++) {
                        float dx = bx - x, dz = bz - z, dy = by - y;
                        if (dx * dx + dz * dz + dy * dy <= radius * radius) {
                            blocks.add(new BlockPos(bx, by, bz));
                        }
                    }
                }
            }

            x += -1 + random.nextInt(2);
            z += -1 + random.nextInt(2);
            y -= random.nextInt(2);
        }

        return List.copyOf(blocks);
    }

    private BoulderShape() {

    }
}
