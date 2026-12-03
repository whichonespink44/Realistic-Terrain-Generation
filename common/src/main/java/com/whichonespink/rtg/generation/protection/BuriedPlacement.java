package com.whichonespink.rtg.generation.protection;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.definition.MarkerDefinitions;

/**
 * Clips writes from a buried structure or sulfur spring while preserving the surrounding surface skin.
 * The placement hooks install this scope around native placement so processors and loot setup still run.
 *
 * <p>Column heights are snapshotted before placement. Block reads are retained lazily within the footprint,
 * and a bounded OutdoorExposure search rejects writes beside space that can't be proven enclosed.
 * Out-of-bounds writes are rejected as well. Rejected material writes nominate a surface marker position.
 *
 * <p>Closing restores the previous thread-local scope. Callers invoke finish() afterwards, outside this
 * scope, so marker writes aren't clipped by it. Markers require both clipped material and retained content.
 */
public final class BuriedPlacement implements AutoCloseable {

    private static final Direction[] SIDES = Direction.values();
    private static final ThreadLocal<BuriedPlacement> CURRENT = new ThreadLocal<>();
    private final BuriedPlacement previous;
    private final WorldGenLevel level;
    private final BoundingBox bounds;
    private final Map<Long, Integer> surfaces = new HashMap<>();
    private final boolean marker;
    private final Map<Long, BlockState> originals = new HashMap<>();
    private final OutdoorExposure exposure;
    private final boolean sulfur;
    private boolean clipped;
    private boolean retained;
    private BlockPos markerPosition;

    public BuriedPlacement(WorldGenLevel level, BoundingBox bounds, boolean marker, boolean sulfur) {

        this.level = level;
        this.bounds = bounds;
        this.marker = marker;
        this.sulfur = sulfur;

        // Snapshot before template writes can alter heightmaps or neighbouring pieces.
        for (int x = bounds.minX() - 1; x <= bounds.maxX() + 1; x++) {
            for (int z = bounds.minZ() - 1; z <= bounds.maxZ() + 1; z++) {
                surfaces.put(BlockPos.asLong(x, 0, z), surface(x, z));
            }
        }

        exposure = new OutdoorExposure(bounds, this::original);
        previous = CURRENT.get();
        CURRENT.set(this);
    }

    public static BuriedPlacement current() {

        return CURRENT.get();
    }

    private int surface(int x, int z) {

        if (!level.hasChunk(x >> 4, z >> 4)) {
            return level.getMinY();
        }

        int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
        var cursor = new BlockPos.MutableBlockPos(x, top, z);
        while (top > level.getMinY()) {
            var state = level.getBlockState(cursor.setY(top));
            if (state.isSolidRender() && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES)
                && state.getFluidState().isEmpty()) {
                break;
            }

            top--;
        }

        return top;
    }

    public boolean allows(BlockPos pos, BlockState state) {

        if (!bounds.isInside(pos)) {
            return false;
        }

        int top = surfaces.getOrDefault(BlockPos.asLong(pos.getX(), 0, pos.getZ()), Integer.MIN_VALUE);
        int ceiling = top;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            ceiling = Math.min(ceiling, surfaces.getOrDefault(
                BlockPos.asLong(pos.getX() + side.getStepX(), 0, pos.getZ() + side.getStepZ()), Integer.MIN_VALUE));
        }

        boolean exposed = pos.getY() >= ceiling - 1;
        if (!exposed) {
            original(pos);
            for (Direction side : SIDES) {
                if (exposure.exposed(pos.relative(side))) {
                    exposed = true;
                    break;
                }
            }
        }

        if (exposed) {
            if (!state.isAir() && !state.is(Blocks.BARRIER) && !state.is(Blocks.STRUCTURE_VOID)) {
                clipped = true;
                var candidate = new BlockPos(pos.getX(), top, pos.getZ());
                if (markerPosition == null || candidate.asLong() < markerPosition.asLong()) {
                    markerPosition = candidate;
                }
            }

            return false;
        }

        return true;
    }

    private BlockState original(BlockPos pos) {

        // Never read outside the already available, snapshotted horizontal footprint.
        if (pos.getX() < bounds.minX() - 1 || pos.getX() > bounds.maxX() + 1
            || pos.getZ() < bounds.minZ() - 1 || pos.getZ() > bounds.maxZ() + 1) {
            return Blocks.AIR.defaultBlockState();
        }

        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return Blocks.AIR.defaultBlockState();
        }

        long key = pos.asLong();
        var state = originals.get(key);
        if (state == null) {
            if (originals.size() >= 65536) {
                return Blocks.AIR.defaultBlockState();
            }

            state = level.getBlockState(pos);
            originals.put(key, state);
        }

        return state;
    }

    public void retained(BlockState state) {

        if (!state.isAir() && !state.is(Blocks.BARRIER)) {
            retained = true;
        }
    }

    public void finish() {

        if (!marker || !clipped || !retained || markerPosition == null) {
            return;
        }

        var definitions = MarkerDefinitions.forLevel(level);
        var settings = sulfur ? definitions.sulfurSprings() : definitions.trailRuins();
        if (sulfur) {
            BuriedPlacementMarkers.sulfurSprings(level, bounds, surfaces, markerPosition, settings);
            return;
        }

        BuriedPlacementMarkers.trailRuins(level, bounds, surfaces, markerPosition, settings);
    }

    @Override
    public void close() {

        if (previous == null) {
            CURRENT.remove();
        }
        else {
            CURRENT.set(previous);
        }
    }
}
