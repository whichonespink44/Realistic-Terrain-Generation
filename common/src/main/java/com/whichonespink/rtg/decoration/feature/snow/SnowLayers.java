package com.whichonespink.rtg.decoration.feature.snow;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Adds authored snow-layer patches through the planned patch placement path.
 *
 * <p>A candidate must contain air or existing snow, and the selected snow state must survive there.
 * The sampled patch size supplies up to eight additional layers, with the final total capped at eight.
 *
 * <p>This is the recipe's Layer Cover brush. It doesn't decide which biomes receive climate-driven
 * snow or replace the separate snow surface painter.
 */
public final class SnowLayers {

    public static final String ID = "rtg:layer_cover";
    public static final String NAME = "Layer Cover";

    public static List<String> materials() {

        return PatchMaterials.vanilla("snow");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, SnowLayers::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        int amount = Math.min(8, size);

        var old = world.getBlockState(position);
        if (!old.isAir() && !old.is(Blocks.SNOW)) {
            return false;
        }

        if (!state.canSurvive(world, position)) {
            return false;
        }

        int layers = old.is(Blocks.SNOW) ? old.getValue(BlockStateProperties.LAYERS) : 0;
        plan.put(position, state.setValue(BlockStateProperties.LAYERS, Math.min(8, layers + amount)));
        return true;
    }
}
