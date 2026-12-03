package com.whichonespink.rtg.decoration.feature.surfacepatch;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.helper.DecorationGround;

/**
 * Replaces exposed soil blocks with materials from a surface-patch palette.
 *
 * <p>PatchPlacement handles scatter, ground search and weighted selection. Each accepted candidate
 * must have air above ordinary soil. Falling replacement blocks additionally require solid-rendering
 * support beneath that soil.
 *
 * <p>Only the block below the anchor is replaced. This brush doesn't build a mound or replace a
 * continuous volume.
 */
public final class SurfacePatches {

    public static final String ID = "rtg:surface_patches";
    public static final String NAME = "Surface Patches";

    public static List<String> materials() {

        return PatchMaterials.vanilla("grass_block podzol coarse_dirt dirt rooted_dirt moss_block gravel tuff stone andesite clay mud ice packed_ice blue_ice");
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("podzol", 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, PatchPlacement::ground,
            SurfacePatches::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        if (DecorationGround.soil(world.getBlockState(position.below())) && world.getBlockState(position).isAir()
            && (!(state.getBlock() instanceof FallingBlock)
            || world.getBlockState(position.below(2)).isSolidRender())) {
            world.setBlock(position.below(), state, 2);
            return true;
        }

        return false;
    }
}
