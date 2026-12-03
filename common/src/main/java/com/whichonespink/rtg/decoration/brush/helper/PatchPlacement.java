package com.whichonespink.rtg.decoration.brush.helper;

import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Scatters ordinary patch candidates and delegates their individual placement.
 *
 * <p>Each sample chooses nearby X/Z coordinates, asks the supplied GroundFinder for an anchor and
 * checks brush placement and the surrounding access window. Material selection uses relative palette
 * weights, then checks the type's material list and optional water-edge requirement.
 *
 * <p>The Placer writes accepted candidates directly. There's no shared footprint plan or rollback here,
 * so feature-specific survival and geometry checks belong to that callback. The default ground search
 * stops at fluids or obstructing blocks rather than searching through them.
 */
public final class PatchPlacement {

    public static String choose(PatchSettings settings, Random random) {

        int total = settings.variants().stream().mapToInt(WeightedBlock::weight).sum();
        if (total == 0) {
            return null;
        }

        int n = random.nextInt(total);
        for (var variant : settings.variants()) {
            if ((n -= variant.weight()) < 0) {
                return variant.block();
            }
        }

        throw new AssertionError();
    }

    public static BlockPos ground(WorldGenLevel world, int x, int z) {

        if (!DecorationWorldAccess.safe(world, new BlockPos(x, 64, z))) {
            return null;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        for (int y = top - 1; y >= Math.max(world.getMinY() + 2, top - 128); y--) {
            var neighborPosition = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                return null;
            }

            var blockState = world.getBlockState(neighborPosition);
            if (DecorationGround.soil(blockState) || DecorationGround.selectedVegetationGround(blockState)
                || blockState.is(Blocks.MOSS_BLOCK) || blockState.is(Blocks.CLAY) || blockState.is(BlockTags.SAND)
                || blockState.is(Blocks.GRAVEL)) {
                return neighborPosition.above();
            }

            if (!blockState.getFluidState().isEmpty() || (!blockState.isAir() && !blockState.is(BlockTags.LEAVES)
                && !blockState.canBeReplaced())) {
                return null;
            }
        }

        return null;
    }

    public static boolean water(WorldGenLevel world, BlockPos position) {

        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = -1; y <= 0; y++) {
                    if (world.getFluidState(position.offset(x, y, z)).is(net.minecraft.tags.FluidTags.WATER)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    public static boolean neighborhood(WorldGenLevel world, BlockPos position) {

        return DecorationWorldAccess.safe(world, position.offset(-3, -3, -3)) && DecorationWorldAccess.safe(world, position.offset(3, 4,
            3));
    }

    public interface GroundFinder {

        BlockPos find(WorldGenLevel world, int x, int z, PlacementFilter filter);
    }

    public interface Placer {

        boolean place(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                      BlockState state, Random random);
    }

    public static BlockPos ground(WorldGenLevel world, int x, int z, PlacementFilter filter) {

        return ground(world, x, z);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random, GroundFinder groundFinder, Placer placer) {

        if (!DecorationWorldAccess.safe(world, origin)) {
            return false;
        }

        var settings = brush.settings(PatchSettings.class);
        boolean changed = false;
        var allowed = PatchBrushes.materials(brush.type());
        for (int i = 0; i < settings.samples(); i++) {
            int x = origin.getX() + random.nextInt(settings.spread() * 2 + 1) - settings.spread();
            int z = origin.getZ() + random.nextInt(settings.spread() * 2 + 1) - settings.spread();
            var position = groundFinder.find(world, x, z, brush.distribution().filters());
            if (position == null || !BrushPlacementRules.placement(world, position, biome) || !neighborhood(world,
                position)) {
                continue;
            }

            String id = choose(settings, random);
            if (id == null) {
                return changed;
            }

            if (!allowed.contains(id)) {
                continue;
            }

            var state = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).defaultBlockState();
            if (settings.waterEdge() && !water(world, position)) {
                continue;
            }

            changed |= placer.place(world, position, biome, brush, state, random);
        }

        return changed;
    }
}
