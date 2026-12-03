package com.whichonespink.rtg.surface.water;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Removes exposed one- or two-block stone caps resting directly on water at sea level.
 * The surface-build hook runs this before those caps can acquire surface materials.
 *
 * <p>Only columns whose heightmap top is at sea level or one block above are considered. Water must be
 * present immediately below sea level and every cap block must be ordinary stone. Writes stay within the
 * supplied chunk and replace only those cap blocks with air.
 */
public final class WaterlineStoneCaps {

    private WaterlineStoneCaps() {

    }

    public static void remove(ChunkAccess chunk, int sea) {

        var pos = new BlockPos.MutableBlockPos();
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        for (int z = startZ; z < startZ + 16; z++) {
            for (int x = startX; x < startX + 16; x++) {
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                if (top < sea || top > sea + 1
                    || !chunk.getBlockState(pos.set(x, sea - 1, z)).is(Blocks.WATER)) {
                    continue;
                }

                // Remove exposed one- or two-block stone caps resting on water before they acquire soil.
                boolean stoneCap = true;
                for (int y = sea; y <= top; y++) {
                    if (!chunk.getBlockState(pos.set(x, y, z)).is(Blocks.STONE)) {
                        stoneCap = false;
                        break;
                    }
                }

                if (stoneCap) {
                    for (int y = top; y >= sea; y--) {
                        chunk.setBlockState(pos.set(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }
}
