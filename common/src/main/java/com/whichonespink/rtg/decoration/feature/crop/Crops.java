package com.whichonespink.rtg.decoration.feature.crop;

import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.helper.PlannedPatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;

/**
 * Plans crop patches with optional farmland conversion and enclosed irrigation.
 *
 * <p>Candidates must be air above farmland, or above ordinary soil when conversion is enabled.
 * If water creation is requested and nearby water is absent, PlacementSupport must find an enclosed
 * irrigation position before the candidate is accepted.
 *
 * <p>The plan includes any new water and farmland before the crop. A random configured age is capped
 * at the selected crop's maximum age. PlannedPatchPlacement checks the full footprint before writing.
 */
public final class Crops {

    public static final String ID = "rtg:crops";
    public static final String NAME = "Crop Patches";

    public static List<String> materials() {

        return PatchMaterials.vanilla("wheat carrots potatoes beetroots");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PlannedPatchPlacement.place(world, origin, biome, brush, random, false, Crops::plan);
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        var settings = brush.settings(PatchSettings.class).options().crop();

        if (!PlacementSupport.air(world, position) || !(state.getBlock() instanceof CropBlock crop)) {
            return false;
        }

        var ground = world.getBlockState(position.below());
        if (!ground.is(Blocks.FARMLAND) && (!settings.convertSoil() || !DecorationGround.soil(ground))) {
            return false;
        }

        if (settings.createWater() && !PlacementSupport.nearWater(world, position)) {
            var water = PlacementSupport.irrigation(world, position, random);
            if (water == null) {
                return false;
            }

            plan.put(water, Blocks.WATER.defaultBlockState());
        }

        if (!ground.is(Blocks.FARMLAND)) {
            plan.put(position.below(), Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE,
                PlacementSupport.nearWater(world, position) || !plan.isEmpty() ? 7 : 0));
        }

        int age = settings.minAge() + random.nextInt(settings.maxAge() - settings.minAge() + 1);
        plan.put(position, crop.getStateForAge(Math.min(age, crop.getMaxAge())));
        return true;
    }
}
