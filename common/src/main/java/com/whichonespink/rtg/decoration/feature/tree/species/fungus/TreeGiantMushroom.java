package com.whichonespink.rtg.decoration.feature.tree.species.fungus;

import java.util.Random;

import net.minecraft.core.BlockPos;

import com.whichonespink.rtg.decoration.feature.mushroom.GiantMushrooms;
import com.whichonespink.rtg.decoration.feature.tree.TreeGenerator;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;

/**
 * Shares the decoration brush's geometry with tree specimens and previews.
 */
public final class TreeGiantMushroom extends TreeGenerator {

    private final boolean domed;

    public TreeGiantMushroom(boolean domed) {

        this.domed = domed;
    }

    @Override
    public boolean generate(TreeCanvas world, Random random, BlockPos origin) {

        if (!isGroundValid(world, origin)) {
            return false;
        }

        var shape = GiantMushrooms.shape(origin, leavesBlock, logBlock, trunkSize, domed, !noLeaves);
        for (var entry : shape.entrySet()) {
            if (!world.getBlockState(entry.getKey()).isAir()) {
                return false;
            }
        }

        for (var entry : shape.entrySet()) {
            if (!world.put(entry.getKey(), entry.getValue())) {
                return false;
            }
        }

        return true;
    }
}
