package com.whichonespink.rtg.decoration.feature.carpet;

import java.util.List;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.MossyCarpetBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.helper.PatchPlacement;
import com.whichonespink.rtg.decoration.brush.helper.PlantPlacement;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Places registered carpet blocks using a surface search suited to existing decorations.
 *
 * <p>The material list includes CarpetBlock and MossyCarpetBlock implementations. Ground search uses
 * the current WORLD_SURFACE heightmap so earlier brush writes, such as logs, can be considered.
 * Explicitly selected supports can stop the search on vegetation that would otherwise be skipped.
 *
 * <p>Fluids and existing carpets reject a column. PatchPlacement handles scatter and filters, then
 * PlantPlacement checks whether the chosen carpet can survive above the selected support.
 */
public final class Carpets {

    public static final String ID = "rtg:carpets";
    public static final String NAME = "Carpets";

    public static List<String> materials() {

        return BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof CarpetBlock
            || b instanceof MossyCarpetBlock).map(b -> BuiltInRegistries.BLOCK.getKey(b).toString()).sorted().toList();
    }

    public static Brush create() {

        var palette = List.of(PatchMaterials.variant("moss_carpet", 100));
        var settings = new PatchSettings(4, 16, 1, 1, 1, false, palette);
        return PatchBrushes.create(ID, NAME, settings, 2, .65);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random) {

        return PatchPlacement.place(world, origin, biome, brush, random, Carpets::ground, Carpets::placeAt);
    }

    private static boolean placeAt(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                                   BlockState state, Random random) {

        return PlantPlacement.place(world, position, biome, brush, state, random, false);
    }

    private static BlockPos ground(WorldGenLevel world, int x, int z, PlacementFilter filter) {

        if (!DecorationWorldAccess.safe(world, new BlockPos(x, 64, z))) {
            return null;
        }

        // The current surface heightmap includes logs placed by earlier brushes. The WG map predates features.
        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 128); y--) {
            var neighborPosition = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                return null;
            }

            var state = world.getBlockState(neighborPosition);
            if (!state.getFluidState().isEmpty()) {
                return null;
            }

            if (state.isAir()) {
                continue;
            }

            if (state.getBlock() instanceof CarpetBlock || state.getBlock() instanceof MossyCarpetBlock) {
                return null;
            }

            // Plants such as wildflowers are not solid carpet supports.
            if (state.getBlock() instanceof VegetationBlock) {
                return null;
            }

            // Search beneath leaves and logs unless explicitly selected as support.
            boolean selected = filter.ground().stream().anyMatch(id -> PlacementFilter.matches(state, id));
            if (!selected && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.canBeReplaced())) {
                continue;
            }

            // A full top face keeps carpets from floating above lower slabs and other partial blocks.
            if (!state.isFaceSturdy(world, neighborPosition, Direction.UP)) {
                return null;
            }

            return neighborPosition.above();
        }

        return null;
    }
}
