package com.whichonespink.rtg.decoration.feature.riverdebris;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlantPlacement;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Uses waterlogged plants as small debris on submerged beds.
 *
 * <p>The default palette mixes dead coral fans. UnderwaterPlacement handles candidate selection and
 * footprint checks, while UnderwaterPlantPlacement requires a surviving state that retains water.
 * Dry materials aren't accepted merely because they're present in an authored palette.
 *
 * <p>This shares the underwater plant placement path rather than generating a separate debris shape.
 */
public final class RiverDebris {

    public static final String ID = "rtg:river_debris";
    public static final String NAME = "River Debris (dead coral)";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:dead_bush_coral_fan", 50),
            new WeightedBlock("minecraft:dead_tube_coral_fan", 30),
            new WeightedBlock("minecraft:dead_horn_coral_fan", 20));
        var settings = new UnderwaterSettings(4, 5, 1, 1, 1, 1, 2, 40, 0, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 1.5);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, RiverDebris::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        return UnderwaterPlantPlacement.plan(world, position, state, plan);
    }
}
