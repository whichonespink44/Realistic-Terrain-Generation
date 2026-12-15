package com.whichonespink.rtg.decoration.feature.tree.helper;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.helper.DecorationGround;

/**
 * Centralises safe world reads and shared ground and replacement rules for tree placement.
 * Generation-region access is restricted to the centre chunk and its immediate neighbours. Other
 * world access requires an existing chunk, and both paths respect the world's height bounds.
 *
 * <p>Unsafe reads return bedrock so geometry treats them as blocked. TreeCanvas adds its own footprint
 * and block-budget checks, while individual tree types can supply more specific ground rules.
 */
public final class TreeWorldAccess {

    public static boolean safe(WorldGenLevel world, BlockPos position) {

        if (position.getY() < world.getMinY() || position.getY() >= world.getMaxY()) {
            return false;
        }

        if (world instanceof WorldGenRegion r) {
            var c = r.getCenter();
            return Math.abs(Math.floorDiv(position.getX(), 16) - c.x()) <= 1 && Math.abs(Math.floorDiv(position.getZ(), 16) - c.z()) <= 1;
        }

        return world.hasChunk(Math.floorDiv(position.getX(), 16), Math.floorDiv(position.getZ(), 16));
    }

    public static boolean soil(BlockState blockState) {

        return selectedTreeGround(blockState) || DecorationGround.selectedVegetationGround(blockState) || blockState.is(Blocks.GRASS_BLOCK) || blockState.is(Blocks.DIRT) || blockState.is(Blocks.PODZOL) || blockState.is(Blocks.COARSE_DIRT) || blockState.is(Blocks.SNOW_BLOCK);
    }

    public static boolean selectedTreeGround(BlockState state) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null || frame.brush == null || (!frame.brush.type().equals("rtg:trees") && !frame.brush.type().equals("rtg:rockside_trees"))
            || state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity() || state.canBeReplaced()) {
            return false;
        }

        for (String id : frame.brush.distribution().filters().ground()) {
            if (PlacementFilter.matches(state, id)) {
                return true;
            }
        }

        return false;
    }

    public static boolean natural(BlockState blockState) {

        return soil(blockState) || blockState.is(Blocks.STONE) || blockState.is(Blocks.GRAVEL) || blockState.is(Blocks.TUFF) || blockState.is(Blocks.SAND) || blockState.is(Blocks.CLAY);
    }

    public static boolean replaceable(BlockState blockState) {

        return blockState.isAir() || blockState.is(Blocks.SNOW) || blockState.is(BlockTags.LEAVES) || (blockState.canBeReplaced() && blockState.getFluidState().isEmpty());
    }

    public static BlockState state(WorldGenLevel world, BlockPos position) {

        return safe(world, position) ? world.getBlockState(position) : Blocks.BEDROCK.defaultBlockState();
    }
}
