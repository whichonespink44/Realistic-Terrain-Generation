package com.whichonespink.rtg.surface;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import com.whichonespink.rtg.surface.condition.LocalSlopeCondition;

/**
 * Chunk-local height samples shared by native cover and the later mix gate.
 */
public final class SurfaceColumns {

    private final int[] heights = new int[256];
    private final NormalNoise noise;

    public SurfaceColumns(ChunkAccess chunk, NormalNoise noise) {

        this.noise = noise;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                heights[z * 16 + x] = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z);
            }
        }
    }

    public int top(int x, int z) {

        return heights[(z & 15) * 16 + (x & 15)];
    }

    public boolean exposed(BiomeSurfaceSettings.Cover cover, int x, int z, int sea) {

        if (!cover.enabled() || !cover.heights().contains(top(x, z), sea)) {
            return false;
        }

        double edge = 0;
        if (cover.variation() != 0) {
            edge = noise.getValue(x * 3.0, 419, z * 3.0);
        }

        return cover.exposed(LocalSlopeCondition.slope(heights, x & 15, z & 15), edge, top(x, z), sea);
    }
}
