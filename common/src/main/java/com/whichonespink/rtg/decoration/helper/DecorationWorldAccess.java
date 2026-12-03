package com.whichonespink.rtg.decoration.helper;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;

/**
 * Checks the shared spatial limits used before decoration reads and writes.
 *
 * <p>Positions must lie inside the world's height range. During WorldGenRegion generation, access is
 * limited to the centre chunk and its immediate neighbours. Other world implementations are checked
 * for an available chunk.
 *
 * <p>This is a position check, not a footprint validator or a block-survival rule. Callers that inspect
 * neighbours must check those positions too.
 */
public final class DecorationWorldAccess {

    public static boolean safe(WorldGenLevel world, BlockPos position) {

        if (position.getY() < world.getMinY() || position.getY() >= world.getMaxY()) {
            return false;
        }

        if (world instanceof WorldGenRegion r) {
            var c = r.getCenter();
            return Math.abs(Math.floorDiv(position.getX(), 16) - c.x()) <= 1 && Math.abs(Math.floorDiv(position.getZ(), 16) - c.z()) <= 1;
        }

        return world.hasChunk(Math.floorDiv(position.getX(), 16), Math.floorDiv(position.getZ(), 16));
    }

}
