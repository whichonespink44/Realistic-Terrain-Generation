package com.whichonespink.rtg.decoration.feature.groundcover;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PlantPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;

/**
 * Places mixed low vegetation through the shared patch and plant helpers.
 *
 * <p>The material catalogue includes registered vegetation and carpet block types, including modded
 * ones, while excluding default states with fluids or block entities. Its sorted list is cached until
 * the block registry's entry count changes.
 *
 * <p>PatchPlacement handles scatter and material selection. PlantPlacement handles survival and block
 * properties, with mature berry ages enabled for sweet berry bushes.
 */
public final class GroundCover {

    public static final String ID = "rtg:ground_cover";
    public static final String NAME = "Ground Cover";

    private record CoverCatalogue(int count, List<String> ids) {

    }

    private static volatile CoverCatalogue coverCatalogue;

    public static List<String> materials() {

        var cached = coverCatalogue;
        int count = BuiltInRegistries.BLOCK.size();
        if (cached != null && cached.count() == count) {
            return cached.ids();
        }

        var ids = BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof VegetationBlock
                || b instanceof CarpetBlock || b instanceof MossyCarpetBlock)
            .filter(b -> !b.defaultBlockState().hasBlockEntity() && b.defaultBlockState().getFluidState().isEmpty())
            .map(b -> BuiltInRegistries.BLOCK.getKey(b).toString()).sorted().toList();
        coverCatalogue = new CoverCatalogue(count, ids);
        return ids;
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("short_grass", 70), PatchMaterials.variant("fern", 15),
            PatchMaterials.variant("tall_grass", 15));
        var settings = new PatchSettings(4, 32, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 8, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground, GroundCover::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, true);
    }
}
