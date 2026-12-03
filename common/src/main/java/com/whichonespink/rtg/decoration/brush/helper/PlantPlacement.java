package com.whichonespink.rtg.decoration.brush.helper;

import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Places small vegetation after choosing its size and applicable block properties.
 *
 * <p>The candidate must be air and the selected state must pass its survival check. Facing, segment
 * or flower counts and optional mature berry ages are assigned before placement. Double plants and
 * cactus or sugar-cane columns receive additional space and biome checks.
 *
 * <p>This helper writes directly to the world. Callers provide an already checked anchor and surrounding
 * access window, especially for the cactus neighbour reads. It doesn't scatter candidates or choose
 * their material.
 */
public final class PlantPlacement {

    public static boolean place(WorldGenLevel world, BlockPos p, String biome, Brush brush,
                                BlockState state, Random random, boolean matureBerries) {

        var settings = brush.settings(PatchSettings.class);
        boolean placed = false;
        if (!world.getBlockState(p).isAir()) {
            return false;
        }

        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                Direction.from2DDataValue(random.nextInt(4)));
        }

        int size = settings.minSize() + random.nextInt(settings.maxSize() - settings.minSize() + 1);
        if (state.hasProperty(BlockStateProperties.SEGMENT_AMOUNT)) {
            state = state.setValue(BlockStateProperties.SEGMENT_AMOUNT, Math.min(4, size));
        }

        if (state.hasProperty(BlockStateProperties.FLOWER_AMOUNT)) {
            state = state.setValue(BlockStateProperties.FLOWER_AMOUNT, Math.min(4, size));
        }

        if (matureBerries && state.is(Blocks.SWEET_BERRY_BUSH)) {
            state = state.setValue(SweetBerryBushBlock.AGE, 2 + random.nextInt(2));
        }

        if (!state.canSurvive(world, p)) {
            return false;
        }

        if (state.getBlock() instanceof DoublePlantBlock) {
            if (!DecorationWorldAccess.safe(world, p.above()) || !PlacementSupport.same(world, p.above(), biome)
                || !world.getBlockState(p.above()).isAir()) {
                return false;
            }

            world.setBlock(p, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER), 2);
            world.setBlock(p.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
            placed = true;
        }
        else if ((state.is(Blocks.SUGAR_CANE) || state.is(Blocks.CACTUS))) {
            boolean valid = true;
            for (int y = 0; y < size; y++) {
                if (!DecorationWorldAccess.safe(world, p.above(y)) || !PlacementSupport.same(world, p.above(y), biome)
                    || !world.getBlockState(p.above(y)).isAir()) {
                    valid = false;
                    break;
                }
            }

            if (valid) {
                if (state.is(Blocks.CACTUS)) {
                    for (int y = 0; y < size; y++) {
                        for (var direction : Direction.Plane.HORIZONTAL) {
                            var side = p.above(y).relative(direction);
                            if (world.getBlockState(side).isSolid() || !world.getFluidState(side).isEmpty()) {
                                valid = false;
                            }
                        }
                    }
                }

                if (valid) {
                    for (int y = 0; y < size; y++) {
                        world.setBlock(p.above(y), state, 2);
                    }

                    placed = true;
                }
            }
        }
        else {
            world.setBlock(p, state, 2);
            placed = true;
        }

        return placed;
    }
}
