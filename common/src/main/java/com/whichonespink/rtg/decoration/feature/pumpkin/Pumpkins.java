package com.whichonespink.rtg.decoration.feature.pumpkin;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PlantPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Defines the pumpkin patch brush and its sparse default distribution.
 *
 * <p>PatchPlacement finds candidates and selects the pumpkin material. PlantPlacement requires air
 * and checks the block state's survival before writing. This brush places pumpkin blocks directly,
 * without stems or a separate crop-growth step.
 */
public final class Pumpkins {

    public static final String ID = "rtg:pumpkins";
    public static final String NAME = "Pumpkins";

    public static List<String> materials() {

        return PatchMaterials.vanilla("pumpkin");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, .15, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground, Pumpkins::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }
}
