package com.whichonespink.rtg.decoration.feature.shrub;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Random;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Places compact shrubs from weighted wood and leaf palettes in a biome recipe.
 * Each attempt chooses its full dimensions before planning a tapered crown and central support.
 * A one-block-high shrub buries its supporting log to keep the visible crown low.
 *
 * <p>The entire plan is checked for safe access, biome ownership, replacement space and shallow ground
 * support before writing. A spacing scan rejects nearby logs and leaves, and leaf distances are
 * computed from the planned logs so foliage uses normal decay rather than persistence.
 *
 * <p>ShrubSettings controls whole-shrub dimensions and materials independently of the tree generators.
 */
public final class Shrubs {

    public static Brush create() {

        return new Brush(UUID.randomUUID().toString(), "Shrubs", "rtg:shrubs", true, new BrushDistribution(6, 64, .65),
            RecipeBook.GSON.toJsonTree(ShrubSettings.defaults()).getAsJsonObject());
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        var settings = brush.settings(ShrubSettings.class);
        int total = settings.variants().stream().mapToInt(ShrubSettings.Palette::weight).sum();
        if (total == 0 || !DecorationWorldAccess.safe(world, origin)) {
            return false;
        }

        int choice = random.nextInt(total);
        ShrubSettings.Palette palette = null;
        for (var variant : settings.variants()) {
            choice -= variant.weight();
            if (choice < 0) {
                palette = variant;
                break;
            }
        }

        var wood = BuiltInRegistries.BLOCK.getValue(Identifier.parse(palette.wood())).defaultBlockState();
        if (wood.hasProperty(RotatedPillarBlock.AXIS)) {
            wood = wood.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        }

        var leaves = BuiltInRegistries.BLOCK.getValue(Identifier.parse(palette.leaves())).defaultBlockState();
        if (!wood.is(BlockTags.LOGS) || !leaves.is(BlockTags.LEAVES)) {
            return false;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.getX(), origin.getZ());
        BlockPos base = null;
        for (int y = top - 1; y >= Math.max(world.getMinY() + 1, top - 64); y--) {
            var pos = new BlockPos(origin.getX(), y, origin.getZ());
            if (!DecorationWorldAccess.safe(world, pos)) {
                return false;
            }

            var state = world.getBlockState(pos);
            if (DecorationGround.decorationGround(state)) {
                base = pos.above();
                break;
            }

            if (!state.isAir() && !state.is(Blocks.SNOW) && !state.is(BlockTags.LEAVES) && !state.canBeReplaced()) {
                return false;
            }
        }

        if (base == null || !BrushPlacementRules.placement(world, base, biome)) {
            return false;
        }

        int height = settings.minHeight() + random.nextInt(settings.maxHeight() - settings.minHeight() + 1);
        int diameter = settings.minDiameter() + random.nextInt(settings.maxDiameter() - settings.minDiameter() + 1);
        int low = -(diameter / 2), high = low + diameter - 1;
        double centre = (low + high) * .5, radius = diameter * .5;

        // Keep the whole crown and its spacing margin clear of existing logs and leaves.
        for (int x = low - settings.spacing(); x <= high + settings.spacing(); x++) {
            for (int z = low - settings.spacing(); z <= high + settings.spacing(); z++) {
                for (int y = 0; y < height; y++) {
                    var pos = base.offset(x, y, z);
                    if (!DecorationWorldAccess.safe(world, pos)) {
                        return false;
                    }

                    var nearby = world.getBlockState(pos);
                    if (nearby.is(BlockTags.LOGS) || nearby.is(BlockTags.LEAVES)) {
                        return false;
                    }
                }
            }
        }

        var plan = new LinkedHashMap<BlockPos, BlockState>();
        for (int y = 0; y < height; y++) {
            double taper = height == 1 ? 1 : 1 - .35 * y / (height - 1.0);
            for (int x = low; x <= high; x++) {
                for (int z = low; z <= high; z++) {
                    double dx = (x - centre) / (radius * taper), dz = (z - centre) / (radius * taper);
                    if (dx * dx + dz * dz > 1) {
                        continue;
                    }

                    plan.put(base.offset(x, y, z), leaves);
                }
            }

            // A continuous central column ensures every woody centre has a leaf cap.
            plan.put(base.above(y), y < height - 1 ? wood : leaves);
        }

        // Buried support keeps a one-high shrub low while using ordinary leaf decay.
        if (height == 1) {
            plan.put(base.below(), wood);
        }

        var distances = new HashMap<BlockPos, Integer>();
        var queue = new ArrayDeque<BlockPos>();
        for (var entry : plan.entrySet()) {
            if (entry.getValue().is(BlockTags.LOGS)) {
                distances.put(entry.getKey(), 0);
                queue.add(entry.getKey());
            }
        }

        while (!queue.isEmpty()) {
            var pos = queue.remove();
            int next = distances.get(pos) + 1;
            for (var direction : Direction.values()) {
                var neighbor = pos.relative(direction);
                if (next <= 6 && plan.containsKey(neighbor) && !distances.containsKey(neighbor)) {
                    distances.put(neighbor, next);
                    queue.add(neighbor);
                }
            }
        }

        for (var entry : plan.entrySet()) {
            var pos = entry.getKey();
            if (!DecorationWorldAccess.safe(world, pos.below(2)) || !DecorationWorldAccess.safe(world, pos)) {
                return false;
            }

            if (!BrushPlacementRules.sameBiome(world, pos, biome)) {
                return false;
            }

            var old = world.getBlockState(pos);
            if (height == 1 && pos.equals(base.below())) {
                if (!DecorationGround.decorationGround(old)) {
                    return false;
                }

                continue;
            }

            if (!old.getFluidState().isEmpty() || (!old.isAir() && !old.is(Blocks.SNOW) && !old.is(BlockTags.REPLACEABLE_BY_TREES)) || old.is(BlockTags.LEAVES)) {
                return false;
            }

            // Require shallow supported terrain, and enforce the height limit from local ground too.
            int depth = 0;
            while (depth <= height + 1) {
                var ground = pos.below(depth + 1);
                if (!DecorationWorldAccess.safe(world, ground)) {
                    return false;
                }

                if (DecorationGround.decorationGround(world.getBlockState(ground))) {
                    break;
                }

                depth++;
            }

            if (depth > height || depth + 1 > settings.maxHeight()) {
                return false;
            }

            var state = entry.getValue();
            if (state.is(BlockTags.LEAVES)) {
                int distance = distances.getOrDefault(pos, 7);
                if (distance == 7) {
                    return false;
                }

                if (state.hasProperty(BlockStateProperties.DISTANCE)) {
                    state = state.setValue(BlockStateProperties.DISTANCE, distance);
                }

                if (state.hasProperty(BlockStateProperties.PERSISTENT)) {
                    state = state.setValue(BlockStateProperties.PERSISTENT, false);
                }

                entry.setValue(state);
            }
        }

        for (var entry : plan.entrySet()) {
            world.setBlock(entry.getKey(), entry.getValue(), 2);
        }

        return true;
    }
}
