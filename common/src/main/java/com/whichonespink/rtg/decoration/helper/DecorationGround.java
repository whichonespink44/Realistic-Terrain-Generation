package com.whichonespink.rtg.decoration.helper;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;

/**
 * Defines shared substrate checks for vegetation and woody decorations.
 *
 * <p>Ordinary soil is accepted directly. Extra brush-selected substrates must also belong to the
 * SUPPORTS_VEGETATION tag and match the active brush's ground filter. That extension is unavailable
 * without an active chunk decoration context and brush.
 *
 * <p>decorationGround additionally accepts solid snow for woody decoration. It isn't a substitute for
 * a plant's own survival check.
 */
public final class DecorationGround {

    public static boolean soil(BlockState state) {

        return state.is(BlockTags.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM);
    }

    /**
     * Additional brush-selected substrate, using vanilla's data-driven vegetation support.
     */
    public static boolean selectedVegetationGround(BlockState state) {

        var frame = ChunkDecorationContext.CURRENT.get();
        return frame != null && frame.brush != null && state.is(BlockTags.SUPPORTS_VEGETATION)
            && frame.brush.distribution().filters().ground().stream().anyMatch(id -> PlacementFilter.matches(state, id));
    }

    /**
     * Solid snow supports authored woody decoration, but is not plant soil.
     */
    public static boolean decorationGround(BlockState state) {

        return soil(state) || selectedVegetationGround(state) || state.is(Blocks.SNOW_BLOCK);
    }

}
