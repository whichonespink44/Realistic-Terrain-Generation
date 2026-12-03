package com.whichonespink.rtg.decoration.feature.aquaticvegetation;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Plans seagrass and kelp through the aquatic patch placement path.
 *
 * <p>PlannedPatchPlacement searches through water for an anchor. The planner checks source-water depth
 * against the aquatic options and requires the chosen state to survive. Tall seagrass adds both halves,
 * while kelp uses patch size for its height, capped by the available depth.
 *
 * <p>This uses PatchSettings and the ordinary patch distribution. RiverSeagrass instead uses the
 * UnderwaterPlacement path and its bed, support and stored-biome checks.
 */
public final class AquaticVegetation {

    public static final String ID = "rtg:aquatic_vegetation";
    public static final String NAME = "Aquatic Vegetation";

    public static List<String> materials() {

        return PatchMaterials.vanilla("seagrass tall_seagrass kelp");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, true, AquaticVegetation::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        var settings = brush.settings(PatchSettings.class).options().aquaticVegetation();
        int depth = PlacementSupport.waterDepth(world, position);
        if (depth < settings.minDepth() || depth > settings.maxDepth()) {
            return false;
        }

        if (state.is(Blocks.TALL_SEAGRASS)) {
            if (depth < 2 || !state.canSurvive(world, position)) {
                return false;
            }

            plan.put(position, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
            plan.put(position.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        }
        else if (state.is(Blocks.KELP)) {
            int height = Math.min(size, depth);
            if (!state.canSurvive(world, position)) {
                return false;
            }

            for (int y = 0; y < height - 1; y++) {
                plan.put(position.above(y), Blocks.KELP_PLANT.defaultBlockState());
            }

            plan.put(position.above(height - 1), state);
        }
        else {
            if (!state.canSurvive(world, position)) {
                return false;
            }

            plan.put(position, state);
        }

        return true;
    }
}
