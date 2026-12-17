package com.whichonespink.rtg.surface;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * Evaluates slope cover using the terrain samples shared by the terrestrial column.
 */
public final class SurfaceColumns {

    private final SurfaceTerrain.Local terrain;
    private final NormalNoise noise;

    public SurfaceColumns(ChunkAccess chunk, NormalNoise noise) {

        this(new SurfaceTerrain.Local(chunk, Heightmap.Types.OCEAN_FLOOR_WG), noise);
    }

    public SurfaceColumns(ChunkAccess chunk, NormalNoise noise, Climate.Sampler sampler) {

        this(new SurfaceTerrain.Local(chunk, Heightmap.Types.OCEAN_FLOOR_WG, sampler), noise);
    }

    SurfaceColumns(SurfaceTerrain.Local terrain, NormalNoise noise) {

        this.terrain = terrain;
        this.noise = noise;
    }

    public int top(int x, int z) {

        return terrain.top(x, z);
    }

    public boolean exposed(BiomeSurfaceSettings.Cover cover, int x, int z, int sea) {

        if (!cover.enabled() || !cover.heights().contains(top(x, z), sea)) {
            return false;
        }

        double edge = 0;
        if (cover.variation() != 0) {
            edge = noise.getValue(x * 3.0, 419, z * 3.0);
        }

        return cover.exposed(terrain.slope(x, z), edge, top(x, z), sea);
    }
}
