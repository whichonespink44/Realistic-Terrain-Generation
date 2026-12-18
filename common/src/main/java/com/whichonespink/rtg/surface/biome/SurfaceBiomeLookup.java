package com.whichonespink.rtg.surface.biome;

import java.util.Arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;

/**
 * Shortcuts the biome manager's seeded corner selection when all eight candidate holders are identical.
 * A null result means the caller must use the normal lookup, not that the biome is missing.
 *
 * <p>A small table reuses uniform and mixed cells for the current source. The surface sequence
 * scope installs a fresh instance for the build and restores the previous thread-local value afterwards.
 * This doesn't approximate biome boundaries or replace their seeded distance calculation.
 */
public final class SurfaceBiomeLookup {

    private static final int SIZE = 512;
    // A chunk spans five shifted cells along each horizontal axis.
    private static final int STRIDE = (SIZE + 4) / 5;
    public static final ThreadLocal<SurfaceBiomeLookup> CURRENT = new ThreadLocal<>();

    private final long[] horizontal = new long[SIZE];
    private final int[] heights = new int[SIZE];

    @SuppressWarnings("unchecked")
    private final Holder<Biome>[] results = (Holder<Biome>[]) new Holder<?>[SIZE];

    private BiomeManager.NoiseBiomeSource source;
    private int cellX;
    private int cellY;
    private int cellZ;
    private Holder<Biome> uniform;

    public Holder<Biome> uniformBiome(BiomeManager.NoiseBiomeSource nextSource, BlockPos pos) {

        int x = (pos.getX() - 2) >> 2;
        int y = (pos.getY() - 2) >> 2;
        int z = (pos.getZ() - 2) >> 2;
        if (source == nextSource && cellX == x && cellY == y && cellZ == z) {
            return uniform;
        }

        if (source != nextSource) {
            // A shifted quart coordinate can never equal Integer.MIN_VALUE.
            Arrays.fill(heights, Integer.MIN_VALUE);
            source = nextSource;
        }

        cellX = x;
        cellY = y;
        cellZ = z;

        // Adjacent heights occupy consecutive slots. Check all coordinates on a collision.
        int slot = (y + (x + z) * STRIDE) & (SIZE - 1);
        long key = ((long) x << 32) | (z & 0xffffffffL);
        if (heights[slot] == y && horizontal[slot] == key) {
            uniform = results[slot];
            return uniform;
        }

        uniform = null;
        Holder<Biome> first = nextSource.getNoiseBiome(x, y, z);
        for (int corner = 1; corner < 8; corner++) {
            Holder<Biome> other = nextSource.getNoiseBiome(x + ((corner >> 2) & 1),
                y + ((corner >> 1) & 1), z + (corner & 1));
            if (other != first) {
                first = null;
                break;
            }
        }

        // A cached null still requires the normal seeded lookup for this block.
        horizontal[slot] = key;
        heights[slot] = y;
        results[slot] = first;
        uniform = first;
        return first;
    }
}
