package com.whichonespink.rtg.decoration.feature.submergedroot;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Plans short horizontal runs of solid waterloggable blocks on a submerged bed.
 *
 * <p>The default material is mangrove roots, but acceptance is based on the solid and waterlogged
 * properties rather than a fixed block id. The selected state is waterlogged and extended in a random
 * horizontal direction, requiring support and source water above every position.
 *
 * <p>UnderwaterPlacement supplies the sampled length and validates the complete water and biome
 * footprint before writing.
 */
public final class SubmergedRoots {

    public static final String ID = "rtg:submerged_roots";
    public static final String NAME = "Submerged Roots";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:mangrove_roots", 100));
        var settings = new UnderwaterSettings(4, 5, 1, 1, 1, 1, 2, 10, 12, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 1.5);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, SubmergedRoots::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!state.hasProperty(BlockStateProperties.WATERLOGGED) || !state.isSolid()) {
            return false;
        }

        state = state.setValue(BlockStateProperties.WATERLOGGED, true);
        var direction = Direction.from2DDataValue(random.nextInt(4));
        for (int i = 0; i < size; i++) {
            var neighborPosition = position.relative(direction, i);
            if (!UnderwaterPlacement.support(world, neighborPosition) || !UnderwaterPlacement.water(world,
                neighborPosition.above())) {
                return false;
            }

            plan.put(neighborPosition, state);
        }

        return true;
    }
}
