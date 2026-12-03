package com.whichonespink.rtg.decoration.feature.fallentree;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Places straight horizontal trunks from a biome recipe's weighted material choices.
 * Axis-bearing blocks follow the horizontal direction; other blocks retain their default state.
 *
 * <p>Every segment must have suitable ground directly below, air at the target and above it, and the
 * required biome ownership. The whole line is checked before any blocks are written, so a failed
 * terrain or clearance check doesn't leave a shortened trunk.
 *
 * <p>This decoration uses FallenTreeSettings rather than running a standing-tree generator.
 */
public final class FallenTrees {

    public static Brush create() {

        var settings = new FallenTreeSettings(3, 7,
            List.of(new WeightedBlock("minecraft:oak_log", 50), new WeightedBlock("minecraft:birch_log", 50)));
        return new Brush(UUID.randomUUID().toString(), "Fallen Trees", "rtg:fallen_trees", true,
            new BrushDistribution(2, 64, 0), RecipeBook.GSON.toJsonTree(settings).getAsJsonObject());
    }

    public static boolean acceptsMaterial(BlockState state) {

        return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity();
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        var settings = brush.settings(FallenTreeSettings.class);
        int total = settings.variants().stream().mapToInt(WeightedBlock::weight).sum();
        if (total == 0) {
            return false;
        }

        int choice = random.nextInt(total);
        String id = null;
        for (var variant : settings.variants()) {
            choice -= variant.weight();
            if (choice < 0) {
                id = variant.block();
                break;
            }
        }

        Identifier key = Identifier.parse(id);
        if (!BuiltInRegistries.BLOCK.containsKey(key)) {
            return false;
        }

        var block = BuiltInRegistries.BLOCK.getValue(key);
        if (!acceptsMaterial(block.defaultBlockState())) {
            return false;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.getX(), origin.getZ());
        BlockPos position = null;
        for (int y = top - 1; y >= Math.max(world.getMinY() + 1, top - 64); y--) {
            var neighborPosition = new BlockPos(origin.getX(), y, origin.getZ());
            if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                return false;
            }

            var state = world.getBlockState(neighborPosition);
            if (DecorationGround.soil(state) || DecorationGround.selectedVegetationGround(state)) {
                position = neighborPosition.above();
                break;
            }

            if (!state.isAir() && !state.is(BlockTags.LEAVES) && !state.canBeReplaced()) {
                return false;
            }
        }

        if (position == null || !BrushPlacementRules.placement(world, position, biome)) {
            return false;
        }

        var direction = Direction.from2DDataValue(random.nextInt(4));
        int length = settings.minLength() + random.nextInt(settings.maxLength() - settings.minLength() + 1);
        var state = block.defaultBlockState();
        if (state.hasProperty(RotatedPillarBlock.AXIS)) {
            state = state.setValue(RotatedPillarBlock.AXIS, direction.getAxis());
        }

        var positions = new ArrayList<BlockPos>();
        for (int n = 0; n < length; n++) {
            var q = position.relative(direction, n);
            if (!DecorationWorldAccess.safe(world, q.above()) || !DecorationWorldAccess.safe(world, q.below())) {
                return false;
            }

            if (!BrushPlacementRules.sameBiome(world, q, biome)) {
                return false;
            }

            if (!(DecorationGround.soil(world.getBlockState(q.below())) || DecorationGround.selectedVegetationGround(world.getBlockState(q.below()))) || !world.getBlockState(q).isAir() || !world.getBlockState(q.above()).isAir()) {
                return false;
            }

            if (!state.canSurvive(world, q)) {
                return false;
            }

            positions.add(q);
        }

        for (var q : positions) {
            world.setBlock(q, state, 2);
        }

        return true;
    }
}
