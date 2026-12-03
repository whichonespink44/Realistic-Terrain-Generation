package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Plans supported slab piles using layered half-block geometry.
 *
 * <p>The brush accepts registered slab materials and finds a ground anchor before sampling width,
 * depth and height. Each occupied column needs sturdy support, and planned positions must be air or
 * snow within the allowed biome footprint. Materials are selected separately for each block.
 *
 * <p>A final planning pass breaks exposed two-by-two level squares by removing half slabs while retaining
 * face connectivity. If it can't resolve a square safely, the attempt is rejected. Only a completed plan
 * is written to the world.
 */
public final class SlabBoulders {

    public static final String ID = "rtg:slab_boulders";

    public static Brush create() {

        return new Brush(UUID.randomUUID().toString(), "Slab Boulders", ID, true, new BrushDistribution(1, 64, .5), RecipeBook.GSON.toJsonTree(SlabBoulderSettings.defaults()).getAsJsonObject());
    }

    public static List<String> materials() {

        var result = new ArrayList<String>();
        for (var block : BuiltInRegistries.BLOCK) {
            if (block instanceof SlabBlock) {
                result.add(BuiltInRegistries.BLOCK.getKey(block).toString());
            }
        }

        Collections.sort(result);
        return result;
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        if (!DecorationWorldAccess.safe(world, origin)) {
            return false;
        }

        var settings = brush.settings(SlabBoulderSettings.class);
        var palette = settings.palette().stream().filter(variant -> variant.weight() > 0 && BuiltInRegistries.BLOCK.getValue(Identifier.parse(variant.block())) instanceof SlabBlock).toList();
        int weight = palette.stream().mapToInt(WeightedBlock::weight).sum();
        if (weight == 0) {
            return false;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, origin.getX(), origin.getZ());
        BlockPos base = null;
        for (int y = top - 1; y >= Math.max(world.getMinY() + 1, top - 64); y--) {
            var neighborPosition = new BlockPos(origin.getX(), y, origin.getZ());
            if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                return false;
            }

            var block = world.getBlockState(neighborPosition);
            if (DecorationGround.decorationGround(block) || block.is(Blocks.STONE) || block.is(Blocks.GRAVEL) || block.is(BlockTags.SAND)) {
                base = neighborPosition.above();
                break;
            }

            if (!block.isAir() && !block.is(Blocks.SNOW) && !block.is(BlockTags.LEAVES) && !block.canBeReplaced()) {
                return false;
            }
        }

        if (base == null || !BrushPlacementRules.placement(world, base, biome)) {
            return false;
        }

        int width = settings.minWidth() + random.nextInt(settings.maxWidth() - settings.minWidth() + 1), depth = settings.minWidth() + random.nextInt(settings.maxWidth() - settings.minWidth() + 1), height = settings.minHeight() + random.nextInt(settings.maxHeight() - settings.minHeight() + 1);
        int[][] columns = LayeredBoulderShape.create(width, depth, height, random);
        var plan = new LinkedHashMap<BlockPos, BlockState>();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                if (columns[x][z] > 0) {
                    var position = base.offset(x - width / 2, 0, z - depth / 2);
                    if (!DecorationWorldAccess.safe(world, position.below()) || !world.getBlockState(position.below()).isFaceSturdy(world, position.below(), Direction.UP)) {
                        return false;
                    }

                    for (int h = 0; h < columns[x][z]; h += 2) {
                        var q = position.above(h / 2);
                        if (!DecorationWorldAccess.safe(world, q) || !BrushPlacementRules.sameBiome(world, q, biome) || (!world.getBlockState(q).isAir() && !world.getBlockState(q).is(Blocks.SNOW))) {
                            return false;
                        }

                        int choice = random.nextInt(weight);
                        String id = null;
                        for (var v : palette) {
                            if ((choice -= v.weight()) < 0) {
                                id = v.block();
                                break;
                            }
                        }

                        var state = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).defaultBlockState().setValue(SlabBlock.TYPE, h + 1 < columns[x][z] ? SlabType.DOUBLE : SlabType.BOTTOM).setValue(SlabBlock.WATERLOGGED, false);
                        plan.put(q, state);
                    }
                }
            }
        }

        if (!breakExposedSquares(world, plan, random)) {
            return false;
        }

        for (var entry : plan.entrySet()) {
            world.setBlock(entry.getKey(), entry.getValue(), 2);
        }

        return !plan.isEmpty();
    }

    /**
     * Last planning step: remove one exposed half slab at a time, retaining the selected material.
     */
    public static boolean breakExposedSquares(WorldGenLevel world, Map<BlockPos, BlockState> plan, Random random) {

        while (true) {
            List<BlockPos> square = null;
            for (var position : plan.keySet()) {
                if (exposed(world, plan, position)) {
                    var four = List.of(position, position.east(), position.south(), position.east().south());
                    int surface = surface(plan.get(position));
                    if (four.stream().allMatch(neighborPosition -> plan.containsKey(neighborPosition) && surface(plan.get(neighborPosition)) == surface && exposed(world, plan, neighborPosition))) {
                        square = new ArrayList<>(four);
                        break;
                    }
                }
            }

            if (square == null) {
                return true;
            }

            Collections.shuffle(square, random);
            boolean removed = false;
            for (var q : square) {
                var original = plan.get(q);
                var candidate = new LinkedHashMap<>(plan);
                if (original.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) {
                    candidate.put(q, original.setValue(SlabBlock.TYPE, SlabType.BOTTOM));
                }
                else {
                    candidate.remove(q);
                }

                if (connected(candidate)) {
                    plan.clear();
                    plan.putAll(candidate);
                    removed = true;
                    break;
                }
            }

            // Never place a disconnected pile or leave an unresolved square behind.
            if (!removed) {
                return false;
            }
        }
    }

    private static int surface(BlockState state) {

        return state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM ? 1 : 2;
    }

    private static boolean exposed(WorldGenLevel world, Map<BlockPos, BlockState> plan, BlockPos position) {

        var state = plan.get(position);
        if (state == null) {
            return false;
        }

        if (state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM) {
            return true;
        }

        return !plan.containsKey(position.above()) && DecorationWorldAccess.safe(world, position.above()) && world.getBlockState(position.above()).isAir();
    }

    private static boolean connected(Map<BlockPos, BlockState> plan) {

        var cells = new HashSet<BlockPos>();
        for (var entry : plan.entrySet()) {
            var position = entry.getKey();
            var type = entry.getValue().getValue(SlabBlock.TYPE);
            if (type != SlabType.TOP) {
                cells.add(new BlockPos(position.getX(), position.getY() * 2, position.getZ()));
            }

            if (type != SlabType.BOTTOM) {
                cells.add(new BlockPos(position.getX(), position.getY() * 2 + 1, position.getZ()));
            }
        }

        if (cells.isEmpty()) {
            return false;
        }

        var queue = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        queue.add(cells.iterator().next());
        while (!queue.isEmpty()) {
            var p = queue.remove();
            if (!seen.add(p)) {
                continue;
            }

            for (var direction : Direction.values()) {
                var neighborPosition = p.relative(direction);
                if (cells.contains(neighborPosition) && !seen.contains(neighborPosition)) {
                    queue.add(neighborPosition);
                }
            }
        }

        return seen.size() == cells.size();
    }

    private SlabBoulders() {

    }
}
