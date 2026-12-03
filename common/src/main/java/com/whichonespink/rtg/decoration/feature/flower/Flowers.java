package com.whichonespink.rtg.decoration.feature.flower;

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

/**
 * Defines the flower brush's material choices, defaults and placement callback.
 *
 * <p>PatchPlacement scatters candidates and selects a weighted material. PlantPlacement handles
 * survival, facing, flower counts and double-height plants. The material list includes flowering
 * ground cover and small azalea blocks as well as ordinary flowers.
 *
 * <p>This places the chosen blocks directly rather than invoking vanilla's flower features.
 */
public final class Flowers {

    public static final String ID = "rtg:flowers";
    public static final String NAME = "Flowers";

    public static List<String> materials() {

        return PatchMaterials.vanilla("dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley wither_rose torchflower sunflower lilac rose_bush peony pitcher_plant pink_petals wildflowers open_eyeblossom closed_eyeblossom azalea flowering_azalea");
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("dandelion", 50), PatchMaterials.variant("poppy", 50));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground, Flowers::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }
}
