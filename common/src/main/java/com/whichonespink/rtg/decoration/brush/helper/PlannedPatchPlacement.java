package com.whichonespink.rtg.decoration.brush.helper;

import java.util.LinkedHashMap;
import java.util.Map;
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
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;

/**
 * Scatters patch candidates whose feature planners collect writes before placement.
 *
 * <p>Ground search supports both dry and aquatic features. Accepted anchors pass brush filters,
 * optional water proximity and material selection before the Planner receives a random size and an
 * empty ordered block map.
 *
 * <p>A rejected or empty plan writes nothing. Every planned position is checked for safe access and
 * biome membership before the map is written in insertion order. This isn't a rollback transaction,
 * and block survival and support checks remain the planner's responsibility.
 */
public final class PlannedPatchPlacement {

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random, boolean aquatic, Planner planner) {

        return place(world, origin, biome, brush, random, aquatic, planner, null);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush,
                                Random random, boolean aquatic, Planner planner, GroundRule extraGround) {

        var settings = brush.settings(PatchSettings.class);
        boolean changed = false;
        for (int i = 0; i < settings.samples(); i++) {
            int x = origin.getX() + random.nextInt(settings.spread() * 2 + 1) - settings.spread(),
                z = origin.getZ() + random.nextInt(settings.spread() * 2 + 1) - settings.spread();
            var position = ground(world, x, z, aquatic, brush, extraGround);
            if (position == null || !BrushPlacementRules.placement(world, position, biome)
                || !brush.distribution().filters().allows(world, position)) {
                continue;
            }

            if (settings.waterEdge() && !PlacementSupport.nearWater(world, position)) {
                continue;
            }

            String id = choose(settings, random);
            if (id == null || !PatchBrushes.materials(brush.type()).contains(id)) {
                continue;
            }

            int size = settings.minSize() + random.nextInt(settings.maxSize() - settings.minSize() + 1);
            var state = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).defaultBlockState();
            var plan = new LinkedHashMap<BlockPos, BlockState>();
            boolean valid = planner.plan(world, position, biome, brush, state, size, random, plan);
            if (!valid || plan.isEmpty()) {
                continue;
            }

            // Validate the entire footprint against the FEATURES-stage window before committing.
            boolean invalidFootprint = false;
            for (var neighborPosition : plan.keySet()) {
                if (!DecorationWorldAccess.safe(world, neighborPosition) || !BrushPlacementRules.sameBiome(world, neighborPosition,
                    biome)) {
                    invalidFootprint = true;
                    break;
                }
            }

            if (invalidFootprint) {
                continue;
            }

            for (var entry : plan.entrySet()) {
                world.setBlock(entry.getKey(), entry.getValue(), 2);
            }

            changed = true;
        }

        return changed;
    }

    private static String choose(PatchSettings settings, Random random) {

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

        return null;
    }

    private static boolean natural(BlockState blockState) {

        return DecorationGround.soil(blockState) || DecorationGround.selectedVegetationGround(blockState)
            || blockState.is(BlockTags.SAND) || blockState.is(Blocks.MOSS_BLOCK)
            || blockState.is(Blocks.PALE_MOSS_BLOCK) || blockState.is(Blocks.CLAY) || blockState.is(Blocks.GRAVEL)
            || blockState.is(Blocks.STONE) || blockState.is(Blocks.MUD) || blockState.is(Blocks.FARMLAND);
    }

    private static BlockPos ground(WorldGenLevel world, int x, int z, boolean aquatic, Brush brush,
                                   GroundRule extraGround) {

        if (!DecorationWorldAccess.safe(world, new BlockPos(x, 64, z))) {
            return null;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 128); y--) {
            var position = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, position)) {
                return null;
            }

            var blockState = world.getBlockState(position);
            if (natural(blockState) || (extraGround != null && extraGround.accepts(world, position, brush, blockState))) {
                return position.above();
            }

            if (blockState.getFluidState().is(FluidTags.WATER)) {
                if (aquatic) {
                    continue;
                }

                return null;
            }

            if (blockState.isAir() || blockState.is(BlockTags.LEAVES) || blockState.is(Blocks.SNOW)
                || blockState.is(Blocks.VINE) || blockState.canBeReplaced()) {
                continue;
            }

            return null;
        }

        return null;
    }

    public interface GroundRule {

        boolean accepts(WorldGenLevel world, BlockPos position, Brush brush, BlockState state);
    }

    public interface Planner {

        boolean plan(WorldGenLevel world, BlockPos position, String biome, Brush brush,
                     BlockState state, int size, Random random, Map<BlockPos, BlockState> plan);
    }
}
