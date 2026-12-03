package com.whichonespink.rtg.surface.biome;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;

/**
 * Shortcuts the biome manager's seeded corner selection when all eight candidate holders are identical.
 * A null result means the caller must use the normal lookup, not that the biome is missing.
 *
 * <p>The last source and shifted quart cell are cached, including a non-uniform result. The surface sequence
 * scope installs a fresh instance for the build and restores the previous thread-local value afterwards.
 * This doesn't approximate biome boundaries or replace their seeded distance calculation.
 */
public final class SurfaceBiomeLookup {

    public static final ThreadLocal<SurfaceBiomeLookup> CURRENT = new ThreadLocal<>();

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

        source = nextSource;
        cellX = x;
        cellY = y;
        cellZ = z;
        uniform = null;
        Holder<Biome> first = nextSource.getNoiseBiome(x, y, z);
        for (int corner = 1; corner < 8; corner++) {
            Holder<Biome> other = nextSource.getNoiseBiome(x + ((corner >> 2) & 1),
                y + ((corner >> 1) & 1), z + (corner & 1));
            if (other != first) {
                return null;
            }
        }

        // Every candidate agrees, so the seeded distance calculation cannot change the result.
        uniform = first;
        return first;
    }
}
