package com.whichonespink.rtg.generation.protection;

import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.definition.MarkerDefinitions;

/**
 * Places surface clues after buried trail-ruin or sulfur placement has finished and its scope has closed.
 * The caller supplies the original surface heights, placement bounds and marker position.
 *
 * <p>Trail markers use a separate position-and-world-seeded random source for their target count and search
 * successive rings within the configured radius. Sulfur places at most one marker, searching up to two
 * blocks away if the initial position fails. Both paths check support, survival and write access.
 *
 * <p>Trail markers replace ground and receive common archaeology loot when brushable. Sulfur markers sit
 * above ground. Neither search clears vegetation to make room.
 */
final class BuriedPlacementMarkers {

    private final WorldGenLevel level;
    private final BoundingBox bounds;
    private final Map<Long, Integer> surfaces;
    private final BlockPos markerPosition;
    private final boolean sulfur;

    private BuriedPlacementMarkers(WorldGenLevel level, BoundingBox bounds, Map<Long, Integer> surfaces,
                                   BlockPos markerPosition, boolean sulfur) {

        this.level = level;
        this.bounds = bounds;
        this.surfaces = surfaces;
        this.markerPosition = markerPosition;
        this.sulfur = sulfur;
    }

    static void trailRuins(WorldGenLevel level, BoundingBox bounds, Map<Long, Integer> surfaces,
                           BlockPos markerPosition, MarkerDefinitions.Marker settings) {

        new BuriedPlacementMarkers(level, bounds, surfaces, markerPosition, false).placeTrailMarkers(settings);
    }

    static void sulfurSprings(WorldGenLevel level, BoundingBox bounds, Map<Long, Integer> surfaces,
                              BlockPos markerPosition, MarkerDefinitions.Marker settings) {

        new BuriedPlacementMarkers(level, bounds, surfaces, markerPosition, true).placeSulfurMarker(settings);
    }

    private void placeTrailMarkers(MarkerDefinitions.Marker settings) {

        var random = RandomSource.create(markerPosition.asLong() ^ level.getSeed());
        int target = settings.minimumBlocks() + random.nextInt(settings.maximumBlocks() - settings.minimumBlocks() + 1);
        int placed = placeMarker(markerPosition, settings) ? 1 : 0;
        for (int radius = 1; radius <= settings.radius() && placed < target; radius++) {
            for (int x = -radius; x <= radius && placed < target; x++) {
                for (int z = -radius; z <= radius && placed < target; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != radius) {
                        continue;
                    }

                    int columnX = markerPosition.getX() + x;
                    int columnZ = markerPosition.getZ() + z;
                    Integer height = surfaces.get(BlockPos.asLong(columnX, 0, columnZ));
                    if (height != null && Math.abs(height - markerPosition.getY()) <= settings.heightTolerance()
                        && placeMarker(new BlockPos(columnX, height, columnZ), settings)) {
                        placed++;
                    }
                }
            }
        }
    }

    private void placeSulfurMarker(MarkerDefinitions.Marker settings) {

        if (placeMarker(markerPosition, settings)) {
            return;
        }

        // Search the existing surface snapshot without clearing vegetation or changing ground.
        for (int radius = 1; radius <= 2; radius++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.max(Math.abs(x), Math.abs(z)) != radius) {
                        continue;
                    }

                    int columnX = markerPosition.getX() + x;
                    int columnZ = markerPosition.getZ() + z;
                    Integer height = surfaces.get(BlockPos.asLong(columnX, 0, columnZ));
                    if (height != null && Math.abs(height - markerPosition.getY()) <= 2
                        && placeMarker(new BlockPos(columnX, height, columnZ), settings)) {
                        return;
                    }
                }
            }
        }
    }

    private boolean placeMarker(BlockPos pos, MarkerDefinitions.Marker settings) {

        if (!bounds.isInside(pos) || !level.ensureCanWrite(pos)) {
            return false;
        }

        var ground = level.getBlockState(pos);
        if (!level.getBlockState(pos.above()).isAir() || !ground.isSolidRender()
            || !ground.getFluidState().isEmpty() || ground.hasBlockEntity()
            || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
            return false;
        }

        var target = sulfur ? pos.above() : pos;
        if (!bounds.isInside(target) || !level.ensureCanWrite(target) || !settings.block().canSurvive(level, target)
            || !level.setBlock(target, settings.block(), 2)) {
            return false;
        }

        // Brushable markers retain native common archaeology loot, including custom brushable materials.
        if (!sulfur && level.getBlockEntity(target) instanceof BrushableBlockEntity brushable) {
            brushable.setLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                Identifier.withDefaultNamespace("archaeology/trail_ruins_common")), target.asLong() ^ level.getSeed());
        }

        return true;
    }

}
