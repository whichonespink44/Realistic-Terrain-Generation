package com.whichonespink.rtg.decoration.brush.settings;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.decoration.helper.DecorationWorldAccess;
import com.whichonespink.rtg.decoration.helper.UndergroundRiverColumns;

/**
 * Checks optional height, substrate and local step limits at a placement anchor.
 *
 * <p>Height bounds are inclusive. Ground entries match block ids or tags prefixed with #, and an empty
 * list accepts any substrate. A negative maxStep disables the slope check. Otherwise the centre is
 * compared with its four neighbouring columns.
 *
 * <p>The step check scans below the ocean-floor heightmap, skipping fluids and replaceable vegetation
 * to estimate solid ground. Safe world access is checked before sampling. This filter doesn't validate
 * the complete footprint or replace each feature's survival rules.
 */
public record PlacementFilter(int minY, int maxY, int maxStep, List<String> ground) {

    public PlacementFilter {

        ground = ground == null ? List.of() : List.copyOf(ground);
        if (minY < -2048 || maxY > 2048 || minY > maxY || maxStep < -1 || maxStep > 16 || ground.size() > 64) {
            throw new IllegalArgumentException("Invalid placement filter");
        }

        for (var id : ground) {
            Identifier.parse(id.startsWith("#") ? id.substring(1) : id);
        }
    }

    public static PlacementFilter defaults() {

        return new PlacementFilter(-2048, 2048, -1, List.of());
    }

    public PlacementFilter minY(int value) {

        return new PlacementFilter(value, Math.max(value, maxY), maxStep, ground);
    }

    public PlacementFilter maxY(int value) {

        return new PlacementFilter(Math.min(minY, value), value, maxStep, ground);
    }

    public PlacementFilter maxStep(int value) {

        return new PlacementFilter(minY, maxY, value, ground);
    }

    public PlacementFilter ground(List<String> v) {

        return new PlacementFilter(minY, maxY, maxStep, v);
    }

    public static boolean matches(BlockState state, String id) {

        var key = Identifier.parse(id.startsWith("#") ? id.substring(1) : id);
        return id.startsWith("#") ? state.is(TagKey.create(Registries.BLOCK, key)) : BuiltInRegistries.BLOCK.containsKey(key) && state.is(BuiltInRegistries.BLOCK.getValue(key));
    }

    private static int groundHeight(WorldGenLevel world, BlockPos position, boolean underground) {

        if (underground) {
            var column = UndergroundRiverColumns.get(world, position.getX(), position.getZ());
            return column == null ? world.getMaxY() : column.bed().getY() + 1;
        }

        int top = world.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, position.getX(), position.getZ());
        for (int y = top - 1; y >= Math.max(world.getMinY(), top - 128); y--) {
            var neighborPosition = new BlockPos(position.getX(), y, position.getZ());
            if (!DecorationWorldAccess.safe(world, neighborPosition)) {
                return top;
            }

            var blockState = world.getBlockState(neighborPosition);
            if (blockState.isAir() || !blockState.getFluidState().isEmpty() || blockState.is(net.minecraft.tags.BlockTags.LEAVES) || blockState.is(net.minecraft.tags.BlockTags.LOGS) || blockState.is(net.minecraft.world.level.block.Blocks.SNOW) || blockState.canBeReplaced()) {
                continue;
            }

            return y + 1;
        }

        return top;
    }

    public boolean allows(WorldGenLevel world, BlockPos position) {

        return allows(world, position, false);
    }

    public boolean allows(WorldGenLevel world, BlockPos position, boolean underground) {

        if (!DecorationWorldAccess.safe(world, position.below()) || position.getY() < minY || position.getY() > maxY) {
            return false;
        }

        if (!ground.isEmpty() && ground.stream().noneMatch(id -> matches(world.getBlockState(position.below()), id))) {
            return false;
        }

        if (maxStep >= 0) {
            int centre = groundHeight(world, position, underground);
            for (var direction : Direction.Plane.HORIZONTAL) {
                var neighborPosition = position.relative(direction);
                if (!DecorationWorldAccess.safe(world, neighborPosition) || Math.abs(groundHeight(world, neighborPosition, underground) - centre) > maxStep) {
                    return false;
                }
            }
        }

        return true;
    }
}
