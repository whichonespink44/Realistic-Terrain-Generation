package com.whichonespink.rtg.decoration.brush.helper;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterPlacementSettings;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Provides local support checks used by planned decoration features.
 *
 * <p>These helpers cover safe air and biome checks, nearby water, attachment blocks and source-water
 * depth. Attachment matching can use an explicit block or tag, otherwise solid-rendering blocks and
 * leaves are accepted after excluding air and fluids.
 *
 * <p>irrigation searches adjacent soil or sand in a randomized direction order for an enclosed water
 * position. It only returns a candidate. The caller decides whether to include it in the plan, and the
 * enclosing placement helper validates the complete footprint.
 */
public final class PlacementSupport {

    public static boolean air(WorldGenLevel world, BlockPos position) {

        return DecorationWorldAccess.safe(world, position) && world.getBlockState(position).isAir();
    }

    public static boolean nearWater(WorldGenLevel world, BlockPos position) {

        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                var neighborPosition = position.offset(x, -1, z);
                if (DecorationWorldAccess.safe(world, neighborPosition)
                    && world.getFluidState(neighborPosition).is(FluidTags.WATER)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static BlockPos irrigation(WorldGenLevel world, BlockPos position, Random random) {

        int start = random.nextInt(4);
        var dirs = Direction.Plane.HORIZONTAL.stream().toList();
        for (int i = 0; i < 4; i++) {
            var neighborPosition = position.below().relative(dirs.get((start + i) % 4));
            if (!DecorationWorldAccess.safe(world, neighborPosition.below()) || !air(world, neighborPosition.above())) {
                continue;
            }

            if (!DecorationGround.soil(world.getBlockState(neighborPosition))
                && !world.getBlockState(neighborPosition).is(BlockTags.SAND)) {
                continue;
            }

            if (!world.getBlockState(neighborPosition.below()).isSolidRender()) {
                continue;
            }

            boolean enclosed = true;
            for (var direction : Direction.Plane.HORIZONTAL) {
                var side = neighborPosition.relative(direction);
                if (!DecorationWorldAccess.safe(world, side) || !world.getBlockState(side).isSolidRender()) {
                    enclosed = false;
                }
            }

            if (enclosed) {
                return neighborPosition;
            }
        }

        return null;
    }

    public static boolean same(WorldGenLevel world, BlockPos position, String biome) {

        return DecorationWorldAccess.safe(world, position) && BrushPlacementRules.sameBiome(world, position, biome);
    }

    public static boolean attachment(BlockState state, String attachment) {

        if (state.isAir() || !state.getFluidState().isEmpty()) {
            return false;
        }

        if (attachment.isEmpty()) {
            return state.isSolidRender() || state.is(BlockTags.LEAVES);
        }

        return PlacementFilter.matches(state, attachment);
    }

    public static int waterDepth(WorldGenLevel world, BlockPos position) {

        int depth = 0;
        for (; depth <= UnderwaterPlacementSettings.MAX_WATER_DEPTH; depth++) {
            var neighborPosition = position.above(depth);
            if (!DecorationWorldAccess.safe(world, neighborPosition) || !world.getBlockState(neighborPosition).is(Blocks.WATER)
                || !world.getFluidState(neighborPosition).isSource()) {
                break;
            }
        }

        return depth;
    }
}
