package com.whichonespink.rtg.surface;

import java.util.Arrays;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import com.whichonespink.rtg.surface.condition.LocalSlopeCondition;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Snapshot for one chunk, generation stage and heightmap. Coordinates are in world blocks.
 */
public final class SurfaceTerrain {

    private final Local local;
    private final int originX;
    private final int originZ;
    private final Climate.Sampler sampler;
    private double[] broad;
    private double[] shelter;
    private double[] hollows;
    private double[] rivers;

    public SurfaceTerrain(ChunkAccess chunk, Heightmap.Types type, Climate.Sampler sampler) {

        local = new Local(chunk, type);
        originX = chunk.getPos().getMinBlockX();
        originZ = chunk.getPos().getMinBlockZ();
        this.sampler = sampler;
    }

    public Local local() {

        return local;
    }

    private static int index(int x, int z) {

        return (z & 15) * 16 + (x & 15);
    }

    public static final class Local {

        private final int[] heights = new int[256];
        private double[] slopes;

        public Local(ChunkAccess chunk, Heightmap.Types type) {

            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    heights[z * 16 + x] = chunk.getHeight(type, x, z);
                }
            }
        }

        public int top(int x, int z) {

            return heights[index(x, z)];
        }

        public double slope(int x, int z) {

            if (slopes == null) {
                slopes = new double[256];
                Arrays.fill(slopes, Double.NaN);
            }

            int i = index(x, z);
            if (Double.isNaN(slopes[i])) {
                slopes[i] = LocalSlopeCondition.slope(heights, x & 15, z & 15);
            }

            return slopes[i];
        }
    }

    public double broadSlope(int x, int z) {

        prepareCorners();
        return interpolate(broad, x, z);
    }

    public double shelter(int x, int z) {

        prepareCorners();
        return interpolate(shelter, x, z);
    }

    /**
     * Older green hollows require rising terrain in at least three directions.
     */
    public double hollow(int x, int z) {

        prepareCorners();
        return interpolate(hollows, x, z);
    }

    public double sample(TerrainConditions.Signal signal, int x, int z, int referenceY) {

        return switch (signal) {
            case ELEVATION -> local.top(x, z) - referenceY;
            case LOCAL_SLOPE -> Math.toDegrees(Math.atan(local.slope(x, z)));
            case BROAD_SLOPE -> Math.toDegrees(Math.atan(broadSlope(x, z)));
            case SHELTER -> shelter(x, z);
            case RIVER_INFLUENCE -> riverInfluence(x, z);
        };
    }

    public double riverInfluence(int x, int z) {

        if (rivers == null) {
            rivers = new double[256];
            Arrays.fill(rivers, Double.NaN);
        }

        int i = index(x, z);
        if (Double.isNaN(rivers[i])) {
            rivers[i] = TerrainMasks.mask("rivers", TerrainSignals.sample(sampler, x, z));
        }

        return rivers[i];
    }

    private double height(int x, int z) {

        return TerrainQueryCache.height(sampler, x, z);
    }

    private void prepareCorners() {

        if (broad != null) {
            return;
        }

        broad = new double[4];
        shelter = new double[4];
        hollows = new double[4];
        double[] rises = new double[4];
        for (int i = 0; i < 4; i++) {
            int x = originX + (i & 1) * 16;
            int z = originZ + (i >> 1) * 16;
            double h = height(x, z);
            rises[0] = height(x - 64, z) - h;
            rises[1] = height(x + 64, z) - h;
            rises[2] = height(x, z - 64) - h;
            rises[3] = height(x, z + 64) - h;
            shelter[i] = (rises[0] + rises[1] + rises[2] + rises[3]) * .25;
            broad[i] = Math.hypot((rises[1] - rises[0]) / 128, (rises[3] - rises[2]) / 128);
            Arrays.sort(rises);
            hollows[i] = rises[1];
        }
    }

    private static double interpolate(double[] values, int x, int z) {

        double u = (x & 15) / 16.0;
        double v = (z & 15) / 16.0;
        return (values[0] * (1 - u) + values[1] * u) * (1 - v) + (values[2] * (1 - u) + values[3] * u) * v;
    }
}
