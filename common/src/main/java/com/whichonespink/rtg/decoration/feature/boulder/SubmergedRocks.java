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
 * Defines the larger submerged-rock brush and its default slab palette.
 *
 * <p>UnderwaterPlacement chooses supported bed candidates and a material, then SubmergedRockPlacement
 * plans the layered slab shape. The shared underwater settings control size, height, depth and optional
 * bank proximity.
 *
 * <p>RiverStones uses the same placement algorithm with smaller default dimensions and more samples.
 */
public final class SubmergedRocks {

    public static final String ID = "rtg:submerged_rocks";
    public static final String NAME = "Submerged Rocks";

    public static Brush create() {

        var palette = List.of(new WeightedBlock("minecraft:stone_slab", 55),
            new WeightedBlock("minecraft:andesite_slab", 30),
            new WeightedBlock("minecraft:mossy_cobblestone_slab", 15));
        var settings = new UnderwaterSettings(4, 1, 2, 4, 2, 4, 2, 40, 0, palette);
        return UnderwaterBrushes.create(ID, NAME, settings, 1);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return UnderwaterPlacement.place(world, origin, biome, brush, random, SubmergedRocks::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        return SubmergedRockPlacement.plan(world, position, settings.rocks(), state, size, random, plan);
    }
}
