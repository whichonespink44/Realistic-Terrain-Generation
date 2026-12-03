package com.whichonespink.rtg.decoration.feature.mushroom;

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
 * Places patches of small red and brown mushrooms.
 *
 * <p>The brush supplies its material palette and defaults to PatchPlacement for scatter and selection.
 * PlantPlacement checks the selected mushroom state's survival at each candidate before writing it.
 *
 * <p>This doesn't grow giant mushrooms or call vanilla's mushroom feature generators.
 */
public final class Mushrooms {

    public static final String ID = "rtg:mushrooms";
    public static final String NAME = "Mushrooms";

    public static List<String> materials() {

        return PatchMaterials.vanilla("brown_mushroom red_mushroom");
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("brown_mushroom", 70), PatchMaterials.variant("red_mushroom", 30));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground, Mushrooms::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }
}
