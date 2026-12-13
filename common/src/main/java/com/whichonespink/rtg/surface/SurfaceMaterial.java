package com.whichonespink.rtg.surface;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Validates authored outputs independently of the blocks they replace.
 */
public final class SurfaceMaterial {

    public static final ThreadLocal<LevelReader> REGION = new ThreadLocal<>();

    private SurfaceMaterial() {

    }

    public static String restriction(BlockState state) {

        if (state.isAir()) {
            return "Air would remove terrain.";
        }

        if (!state.getFluidState().isEmpty()) {
            return "Fluids require separate placement.";
        }

        if (state.hasBlockEntity()) {
            return "Requires a block entity.";
        }

        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
            || state.hasProperty(BlockStateProperties.BED_PART)) {
            return "Requires more than one block.";
        }

        if (state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)
            || state.is(Blocks.MOVING_PISTON) || state.is(Blocks.PISTON_HEAD) || state.is(Blocks.STRUCTURE_VOID)
            || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT) || state.is(Blocks.BUBBLE_COLUMN)) {
            return "Technical block requiring special placement.";
        }

        return "";
    }

    public static BlockState resolve(String name) {

        if (name.isEmpty()) {
            return null;
        }

        var id = Identifier.tryParse(name);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
            return null;
        }

        var state = BuiltInRegistries.BLOCK.getValue(id).defaultBlockState();
        return restriction(state).isEmpty() ? state : null;
    }

    static boolean supports(BlockState above, BlockState support, BlockGetter blocks, BlockPos pos) {

        return !(above.getBlock() instanceof FallingBlock)
            || !FallingBlock.isFree(support) && support.isFaceSturdy(blocks, pos, Direction.UP);
    }

    public static boolean supported(BlockState state, BlockGetter blocks, BlockPos pos, LevelReader region) {

        if (state == null) {
            return false;
        }

        if (state.getBlock() instanceof FallingBlock) {
            var below = pos.below();
            if (!supports(state, blocks.getBlockState(below), blocks, below)) {
                return false;
            }
        }

        // Native rules run top down. A later filler must not undermine a falling block.
        if (!state.isFaceSturdy(blocks, pos, Direction.UP) || FallingBlock.isFree(state)) {
            if (blocks.getBlockState(pos.above()).getBlock() instanceof FallingBlock) {
                return false;
            }
        }

        return region == null || state.canSurvive(region, pos);
    }
}
