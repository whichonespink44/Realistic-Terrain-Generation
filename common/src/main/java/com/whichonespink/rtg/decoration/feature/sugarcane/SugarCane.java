package com.whichonespink.rtg.decoration.feature.sugarcane;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.ColumnPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;

/**
 * Plans sugar-cane columns and optional irrigation for otherwise unsuitable candidates.
 *
 * <p>ColumnPlacement checks vertical clearance first. If the cane state can't survive, the createWater
 * option permits an enclosed irrigation search beside soil or sand. Without a suitable water position,
 * the candidate is rejected.
 *
 * <p>The water and cane blocks are queued together for PlannedPatchPlacement's footprint checks.
 * Existing suitable ground is retained.
 */
public final class SugarCane {

    public static final String ID = "rtg:sugar_cane";
    public static final String NAME = "Sugar Cane";

    public static List<String> materials() {

        return PatchMaterials.vanilla("sugar_cane");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 3, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, SugarCane::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!ColumnPlacement.clear(world, position, state, size)) {
            return false;
        }

        var settings = brush.settings(PatchSettings.class).options().sugarCane();
        if (!state.canSurvive(world, position)) {
            var soil = world.getBlockState(position.below());
            if (!settings.createWater() || (!DecorationGround.soil(soil) && !soil.is(BlockTags.SAND))) {
                return false;
            }

            var water = PlacementSupport.irrigation(world, position, random);
            if (water == null) {
                return false;
            }

            plan.put(water, Blocks.WATER.defaultBlockState());
        }

        ColumnPlacement.fill(position, state, size, plan);
        return true;
    }
}
