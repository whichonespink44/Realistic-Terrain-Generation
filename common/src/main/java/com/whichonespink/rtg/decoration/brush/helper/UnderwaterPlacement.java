package com.whichonespink.rtg.decoration.brush.helper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverColumns;

/**
 * Finds underwater bed candidates and validates planned brush footprints before writing them.
 *
 * <p>Only BIOME targets are supported. Candidates must pass stored biome membership, placement filters,
 * bed support, source-water depth and optional bank proximity checks. A weighted palette supplies the
 * material, then the feature's Planner fills an ordered map of proposed blocks.
 *
 * <p>Covered rivers reuse the decoration pass's bed queries and water-level biome ownership.
 * Ordinary surface water retains stored biome checks. Every proposed position must still be source water
 * in the same applicable biome before any writes for
 * that plan begin. Writes aren't rolled back if the world rejects one. Sampling and the size draw are
 * shared across planners, including plant planners that don't use the size value.
 */
public final class UnderwaterPlacement {

    public static boolean handles(Brush brush) {

        var entry = BrushRegistry.entry(brush.type());
        return brush.custom() == null && entry != null && entry.family() == BrushRegistry.Family.UNDERWATER;
    }

    public static boolean matchesBiome(WorldGenLevel world, BlockPos position, String id) {

        var column = UndergroundRiverColumns.get(world, position.getX(), position.getZ());
        if (column != null && column.contains(position)) {
            return column.biome().equals(id);
        }

        return BrushPlacementRules.sameBiome(world, position, id);
    }

    public interface Planner {

        boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings, BlockState state,
                     int size, Random random, Map<BlockPos, BlockState> plan);
    }

    public static boolean water(WorldGenLevel world, BlockPos position) {

        return DecorationWorldAccess.safe(world, position) && world.getBlockState(position).is(Blocks.WATER)
            && world.getFluidState(position).isSource();
    }

    private static boolean ground(BlockState blockState) {

        return blockState.is(BlockTags.DIRT) || blockState.is(BlockTags.SAND)
            || blockState.is(BlockTags.BASE_STONE_OVERWORLD) || blockState.is(Blocks.GRAVEL)
            || blockState.is(Blocks.CLAY) || blockState.is(Blocks.MUD)
            || blockState.is(Blocks.MUDDY_MANGROVE_ROOTS) || blockState.is(Blocks.MOSS_BLOCK)
            || blockState.is(Blocks.MOSSY_COBBLESTONE) || blockState.is(Blocks.COBBLESTONE);
    }

    // Covered water follows its river identity. Other water retains stored biome boundaries.
    private static boolean biome(WorldGenLevel world, BlockPos position, String id) {

        if (!DecorationWorldAccess.safe(world, position)) {
            return false;
        }

        var column = UndergroundRiverColumns.get(world, position.getX(), position.getZ());
        if (column != null && column.contains(position)) {
            return column.biome().equals(id);
        }

        return world.getChunk(position.getX() >> 4,
            position.getZ() >> 4).getNoiseBiome(QuartPos.fromBlock(position.getX()),
            QuartPos.fromBlock(position.getY()),
            QuartPos.fromBlock(position.getZ())).unwrapKey().map(k -> k.identifier().toString().equals(id)).orElse(false);
    }

    private static BlockPos bed(WorldGenLevel world, int x, int z) {

        var probe = new BlockPos(x, world.getSeaLevel(), z);
        if (!DecorationWorldAccess.safe(world, probe)) {
            return null;
        }

        var column = UndergroundRiverColumns.get(world, x, z);
        if (column != null) {
            var position = column.bed().above();
            return ground(world.getBlockState(column.bed())) && water(world, position) ? position : null;
        }

        int top = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 64); y--) {
            var position = new BlockPos(x, y, z);
            var state = world.getBlockState(position);
            if (ground(state)) {
                return water(world, position.above()) ? position.above() : null;
            }

            if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(Blocks.SNOW) || state.is(Blocks.ICE)
                || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS) || state.is(Blocks.WATER)) {
                continue;
            }

            return null;
        }

        return null;
    }

    private static int depth(WorldGenLevel world, BlockPos position, int limit) {

        int n = 0;
        while (n <= limit && water(world, position.above(n))) {
            n++;
        }

        return n;
    }

    private static boolean nearBank(WorldGenLevel world, BlockPos position, int waterY, int reach) {

        if (reach == 0) {
            return true;
        }

        var underground = UndergroundRiverColumns.get(world, position.getX(), position.getZ());
        for (var direction : Direction.Plane.HORIZONTAL) {
            for (int n = 2; n <= reach; n += 2) {
                var neighborPosition = position.relative(direction, n);
                if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                    continue;
                }

                if (underground != null) {
                    for (int y = waterY; y <= waterY + 6; y++) {
                        var bank = new BlockPos(neighborPosition.getX(), y, neighborPosition.getZ());
                        if (DecorationWorldAccess.safe(world, bank.above())
                            && ground(world.getBlockState(bank)) && world.getBlockState(bank.above()).isAir()) {
                            return true;
                        }
                    }

                    continue;
                }

                int y = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, neighborPosition.getX(),
                    neighborPosition.getZ()) - 1;
                var groundPos = new BlockPos(neighborPosition.getX(), y, neighborPosition.getZ());
                if (y >= waterY && DecorationWorldAccess.safe(world, groundPos.above())
                    && ground(world.getBlockState(groundPos)) && world.getFluidState(groundPos.above()).isEmpty()) {
                    return true;
                }
            }
        }

        return false;
    }

    private static BlockState choose(UnderwaterSettings settings, Random random) {

        int total = settings.palette().stream().mapToInt(WeightedBlock::weight).sum();
        if (total == 0) {
            return null;
        }

        int n = random.nextInt(total);
        for (var variant : settings.palette()) {
            if ((n -= variant.weight()) < 0) {
                var id = Identifier.parse(variant.block());
                return BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.getValue(id).defaultBlockState() : null;
            }
        }

        return null;
    }

    public static boolean support(WorldGenLevel world, BlockPos position) {

        return DecorationWorldAccess.safe(world, position.below()) && ground(world.getBlockState(position.below()))
            && world.getBlockState(position.below()).isFaceSturdy(world, position.below(), Direction.UP);
    }

    public static boolean place(WorldGenLevel world, BlockPos origin, String id, Brush brush,
                                Random random, Planner planner) {

        if (brush.target() != BrushTarget.BIOME) {
            return false;
        }

        var settings = brush.settings(UnderwaterSettings.class);
        var placement = settings.placement();
        boolean changed = false;
        for (int attempt = 0; attempt < placement.samples(); attempt++) {
            var position = bed(world,
                origin.getX() + random.nextInt(2 * placement.spread() + 1) - placement.spread(),
                origin.getZ() + random.nextInt(2 * placement.spread() + 1) - placement.spread());
            if (position == null || !biome(world, position, id) || !brush.distribution().filters().allows(world,
                position, UndergroundRiverColumns.get(world, position.getX(), position.getZ()) != null)
                || !support(world, position)) {
                continue;
            }

            int waterDepth = depth(world, position, placement.maxDepth());
            if (waterDepth < placement.minDepth() || waterDepth > placement.maxDepth() || !nearBank(world, position,
                position.getY() + waterDepth - 1, placement.bankReach())) {
                continue;
            }

            var state = choose(settings, random);
            if (state == null || state.hasBlockEntity()) {
                continue;
            }

            var plan = new LinkedHashMap<BlockPos, BlockState>();

            // Plant brushes also consume this draw, even though their shape ignores size.
            int size = settings.minSize() + random.nextInt(settings.maxSize() - settings.minSize() + 1);
            boolean valid = planner.plan(world, position, settings, state, size, random, plan);
            if (!valid || plan.isEmpty()) {
                continue;
            }

            boolean invalidFootprint = false;
            for (var neighborPosition : plan.keySet()) {
                if (!water(world, neighborPosition) || !biome(world, neighborPosition, id)) {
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
}
