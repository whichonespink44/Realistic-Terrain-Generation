package com.whichonespink.rtg.decoration.brush.helper;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Checks clearance and records vertical columns for cactus and sugar-cane planners.
 *
 * <p>Both operations cap the column at 32 blocks. Clearance requires air throughout, with additional
 * safe horizontal neighbour checks for cactus to exclude solid blocks and fluids.
 *
 * <p>fill only adds positions to the supplied plan. It doesn't check substrate, survival or biome
 * membership, and it doesn't write to the world. The feature planner and PlannedPatchPlacement handle
 * those parts of the attempt.
 */
public final class ColumnPlacement {

    public static boolean clear(WorldGenLevel world, BlockPos position, BlockState state, int size) {

        size = Math.min(size, 32);
        boolean cactus = state.is(Blocks.CACTUS);
        for (int y = 0; y < size; y++) {
            var neighborPosition = position.above(y);
            if (!PlacementSupport.air(world, neighborPosition)) {
                return false;
            }

            if (cactus) {
                for (var direction : Direction.Plane.HORIZONTAL) {
                    var side = neighborPosition.relative(direction);
                    if (!DecorationWorldAccess.safe(world, side) || world.getBlockState(side).isSolid()
                        || !world.getFluidState(side).isEmpty()) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    public static void fill(BlockPos position, BlockState state, int size, Map<BlockPos, BlockState> plan) {

        for (int y = 0; y < Math.min(size, 32); y++) {
            plan.put(position.above(y), state);
        }
    }
}
