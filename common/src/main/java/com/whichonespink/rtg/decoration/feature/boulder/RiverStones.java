package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Defines a scattered underwater stone brush with small slab defaults.
 *
 * <p>This shares SubmergedRockPlacement with SubmergedRocks. Its defaults produce single half-height
 * stones, but authored size and height settings can produce larger shapes through the same planner.
 *
 * <p>UnderwaterPlacement checks the bed, water depth and stored biome. The river name doesn't restrict
 * placement to river biomes. Recipes decide where the brush is used.
 */
public final class RiverStones {

    public static final String ID = "rtg:river_stones";
    public static final String NAME = "River Stones";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:stone_slab", 55),
            new WeightedBlock("minecraft:andesite_slab", 30),
            new WeightedBlock("minecraft:mossy_cobblestone_slab", 15));
        var settings = new UnderwaterSettings(4, 5, 1, 1, 1, 1, 2, 40, 0, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 1.5);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, RiverStones::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        return SubmergedRockPlacement.plan(world, position, settings.rocks(), state, size, random, plan);
    }
}
