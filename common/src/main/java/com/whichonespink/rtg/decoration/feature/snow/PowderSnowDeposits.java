package com.whichonespink.rtg.decoration.feature.snow;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.helper.DecorationGround;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Places bounded deposits beneath intact ground.
 */
public final class PowderSnowDeposits {

    public static final String ID = "rtg:powder_snow_deposits";

    public static Brush create() {

        return new Brush(UUID.randomUUID().toString(), "Powder Snow Deposits", ID, true,
            new BrushDistribution(.5, 64, .3),
            RecipeBook.GSON.toJsonTree(PowderSnowSettings.defaults()).getAsJsonObject());
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String biome, Brush brush, Random random) {

        var settings = brush.settings(PowderSnowSettings.class);
        Set<BlockPos> deposit = new LinkedHashSet<>();
        int radius = 1 + random.nextInt(settings.radius());
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }

                BlockPos column = origin.offset(dx, 0, dz);
                if (!DecorationWorldAccess.safe(world, column)) {
                    continue;
                }

                BlockPos ground = ground(world, column.getX(), column.getZ(), settings);
                if (ground == null || !BrushPlacementRules.placement(world, ground.above(), biome)
                    || protectedColumn(ground, settings)) {
                    continue;
                }

                BlockPos top = ground.below();
                int depth = 1 + random.nextInt(settings.depth());
                boolean valid = true;
                for (int d = 0; d < depth; d++) {
                    BlockPos pos = top.below(d);
                    if (!replaceableGround(world, pos) || !enclosed(world, pos)) {
                        valid = false;
                        break;
                    }
                }

                if (valid) {
                    for (int d = 0; d < depth; d++) {
                        deposit.add(top.below(d));
                    }
                }
            }
        }

        for (BlockPos pos : deposit) {
            world.setBlock(pos, Blocks.POWDER_SNOW.defaultBlockState(), 2);
        }

        return !deposit.isEmpty();
    }

    public static BlockPos ground(WorldGenLevel world, int x, int z, PowderSnowSettings settings) {

        BlockPos probe = new BlockPos(x, world.getMinY() + 1, z);
        if (!DecorationWorldAccess.safe(world, probe)) {
            return null;
        }

        int top = world.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        int bottom = Math.max(world.getMinY() + settings.depth() + 2, top - 48);
        for (int y = top - 1; y >= bottom; y--) {
            BlockPos pos = new BlockPos(x, y, z);
            if (!DecorationWorldAccess.safe(world, pos)) {
                continue;
            }

            BlockState state = world.getBlockState(pos);
            if (replaceableGround(world, pos) && clear(world, pos.above())) {
                return pos;
            }

            if (!state.isAir() && !state.is(Blocks.SNOW)
                && !state.is(BlockTags.LEAVES) && !state.canBeReplaced()) {
                return null;
            }
        }

        return null;
    }

    private static boolean protectedColumn(BlockPos ground, PowderSnowSettings settings) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null) {
            return false;
        }

        var chunk = new ChunkPos(Math.floorDiv(frame.origin.getX(), 16), Math.floorDiv(frame.origin.getZ(), 16));
        // Neighbouring chunks can reference structure starts beyond this generation region.
        if (Math.floorDiv(ground.getX(), 16) != chunk.x() || Math.floorDiv(ground.getZ(), 16) != chunk.z()) {
            return true;
        }

        if (frame.structures == null) {
            return false;
        }

        long key = ((long) chunk.x() << 32) ^ (chunk.z() & 0xffffffffL);
        var bounds = frame.powderSnowStructures.get(key);
        if (bounds == null) {
            bounds = new ArrayList<BoundingBox>();
            for (var start : frame.structures.startsForStructure(chunk, PowderSnowDeposits::protectStructure)) {
                for (var piece : start.getPieces()) {
                    bounds.add(piece.getBoundingBox());
                }
            }

            frame.powderSnowStructures.put(key, bounds);
        }

        for (var box : bounds) {
            if (intersects(ground, settings, box)) {
                return true;
            }
        }

        return false;
    }

    public static boolean intersects(BlockPos ground, PowderSnowSettings settings, BoundingBox box) {

        return ground.getX() >= box.minX() && ground.getX() <= box.maxX()
            && ground.getZ() >= box.minZ() && ground.getZ() <= box.maxZ()
            && ground.getY() - settings.depth() <= box.maxY()
            && ground.getY() + 8 >= box.minY();
    }

    private static boolean protectStructure(Structure structure) {

        return true;
    }

    private static boolean rock(BlockState state) {

        return state.is(BlockTags.BASE_STONE_OVERWORLD);
    }

    private static boolean clear(WorldGenLevel world, BlockPos pos) {

        if (!DecorationWorldAccess.safe(world, pos)) {
            return false;
        }

        BlockState state = world.getBlockState(pos);
        return state.isAir() || state.is(Blocks.SNOW);
    }

    private static boolean replaceableGround(WorldGenLevel world, BlockPos pos) {

        if (!DecorationWorldAccess.safe(world, pos)) {
            return false;
        }

        BlockState state = world.getBlockState(pos);
        return !state.hasBlockEntity() && state.getFluidState().isEmpty()
            && (DecorationGround.soil(state) || state.is(Blocks.SNOW_BLOCK) || rock(state))
            && state.isCollisionShapeFullBlock(world, pos);
    }

    private static boolean enclosed(WorldGenLevel world, BlockPos pos) {

        for (Direction direction : Direction.values()) {
            if (!replaceableGround(world, pos.relative(direction))) {
                return false;
            }
        }

        return true;
    }

    private PowderSnowDeposits() {

    }
}
