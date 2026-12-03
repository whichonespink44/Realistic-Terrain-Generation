package com.whichonespink.rtg.decoration.feature.submergedlog;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Plans horizontal log segments resting on a submerged bed.
 *
 * <p>The selected material must belong to the logs tag and expose an axis property. A random horizontal
 * direction sets both the segment direction and log axis. Every position needs bed support and source
 * water above it.
 *
 * <p>UnderwaterPlacement supplies the sampled length and checks the complete segment for source water
 * and stored biome membership before applying the plan.
 */
public final class SubmergedLogs {

    public static final String ID = "rtg:submerged_logs";
    public static final String NAME = "Submerged Logs";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:oak_log", 75),
            new WeightedBlock("minecraft:dark_oak_log", 25));
        var settings = new UnderwaterSettings(0, 1, 2, 6, 1, 1, 2, 10, 12, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 0.5);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, SubmergedLogs::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!state.is(BlockTags.LOGS) || !state.hasProperty(RotatedPillarBlock.AXIS)) {
            return false;
        }

        var direction = Direction.from2DDataValue(random.nextInt(4));
        state = state.setValue(RotatedPillarBlock.AXIS, direction.getAxis());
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
