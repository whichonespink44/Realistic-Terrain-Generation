package com.whichonespink.rtg.decoration.feature.aquaticvegetation;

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
 * Defines an underwater brush with short and tall seagrass defaults.
 *
 * <p>UnderwaterPlacement finds supported bed candidates and checks depth, source water and stored biome
 * membership. UnderwaterPlantPlacement builds the plant states, including both halves of tall seagrass.
 *
 * <p>The river name describes the default brush. The recipe decides which biomes use it, and the shared
 * underwater settings can further restrict depth and bank proximity.
 */
public final class RiverSeagrass {

    public static final String ID = "rtg:river_seagrass";
    public static final String NAME = "River Seagrass";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:seagrass", 80),
            new WeightedBlock("minecraft:tall_seagrass", 20));
        var settings = new UnderwaterSettings(4, 16, 1, 1, 1, 1, 2, 40, 0, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 3);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, RiverSeagrass::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        return UnderwaterPlantPlacement.plan(world, position, state, plan);
    }
}
