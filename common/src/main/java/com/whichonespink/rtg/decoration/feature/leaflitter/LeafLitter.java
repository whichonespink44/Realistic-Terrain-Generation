package com.whichonespink.rtg.decoration.feature.leaflitter;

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
 * Defines a patch brush for leaf litter and similar small ground-cover blocks.
 *
 * <p>The palette can select leaf litter, pink petals or wildflowers. PatchPlacement scatters candidates,
 * then PlantPlacement applies survival checks and turns the sampled size into the selected block's
 * segment or flower count where that property exists.
 *
 * <p>Patch size controls those block properties rather than creating a continuous carpet footprint.
 */
public final class LeafLitter {

    public static final String ID = "rtg:leaf_litter";
    public static final String NAME = "Leaf Litter";

    public static List<String> materials() {

        return PatchMaterials.vanilla("leaf_litter pink_petals wildflowers");
    }

    public static Brush create() {

        var palette = List.of(new WeightedBlock(materials().getFirst(), 100));
        var settings = new PatchSettings(4, 16, 1, 4, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground, LeafLitter::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }
}
