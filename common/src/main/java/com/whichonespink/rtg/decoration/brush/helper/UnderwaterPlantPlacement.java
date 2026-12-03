package com.whichonespink.rtg.decoration.brush.helper;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Builds a small plant plan that preserves water at the chosen position.
 *
 * <p>Waterloggable states are waterlogged before checking their fluid and survival properties. Dry
 * materials are rejected even if an authoring picker allowed them. Tall seagrass needs source water
 * above and adds both halves to the plan.
 *
 * <p>No world writes happen here. UnderwaterPlacement checks the complete footprint's water and stored
 * biome membership before applying the plan.
 */
public final class UnderwaterPlantPlacement {

    public static boolean plan(WorldGenLevel world, BlockPos position, BlockState state, Map<BlockPos,
        BlockState> plan) {

        // Do not permit arbitrary dry blocks to erase water when chosen in the open block picker.
        if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
            state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        }

        if (!state.getFluidState().is(FluidTags.WATER) || !state.canSurvive(world, position)) {
            return false;
        }

        if (state.is(Blocks.TALL_SEAGRASS)) {
            if (!UnderwaterPlacement.water(world, position.above())) {
                return false;
            }

            plan.put(position, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
            plan.put(position.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        }
        else {
            plan.put(position, state);
        }

        return true;
    }
}
