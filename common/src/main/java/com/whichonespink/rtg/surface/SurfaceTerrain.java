package com.whichonespink.rtg.surface;

import java.util.Arrays;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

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
    private double[] valleys;
    private double[] lakes;
    private int signalIndex = -1;
    private TerrainSignals columnSignals;

    public SurfaceTerrain(ChunkAccess chunk, Heightmap.Types type, Climate.Sampler sampler) {

        local = new Local(chunk, type, sampler);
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
        private final Climate.Sampler sampler;
        private int[] anchored;
        private int[] padded;
        private double[] slopes;

        public Local(ChunkAccess chunk, Heightmap.Types type) {

            this(chunk, type, null);
        }

        public Local(ChunkAccess chunk, Heightmap.Types type, Climate.Sampler sampler) {

            this.sampler = sampler;

            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    heights[z * 16 + x] = chunk.getHeight(type, x, z);
                }
            }
        }

        // Four-block noise cells with a three-block margin around the chunk.
        private static int[] fieldHeights(Climate.Sampler sampler, int originX, int originZ) {

            double[] grid = new double[49];
            for (int z = 0; z < 7; z++) {
                for (int x = 0; x < 7; x++) {
                    grid[z * 7 + x] = TerrainQueryCache.height(sampler, originX + x * 4 - 4, originZ + z * 4 - 4);
                }
            }

            int[] result = new int[22 * 22];
            for (int z = 0; z < 22; z++) {
                double dz = ((z + 1) & 3) * .25;
                int row = ((z + 1) >> 2) * 7;
                for (int x = 0; x < 22; x++) {
                    double dx = ((x + 1) & 3) * .25;
                    int i = row + ((x + 1) >> 2);
                    double north = grid[i] * (1 - dx) + grid[i + 1] * dx;
                    double south = grid[i + 7] * (1 - dx) + grid[i + 8] * dx;
                    result[z * 22 + x] = (int) Math.floor(north * (1 - dz) + south * dz);
                }
            }

            return result;
        }

        private static double centredSlope(int[] grid, int x, int z) {

            int riseX = 0;
            int riseZ = 0;
            for (int row = 0; row < 7; row++) {
                int start = (z + row) * 22 + x;
                for (int column = 0; column < 7; column++) {
                    int h = grid[start + column];
                    riseX += (column - 3) * h;
                    riseZ += (row - 3) * h;
                }
            }

            // Each axis has seven rows of squared offsets summing to 7 * 28.
            return Math.hypot(riseX / 196.0, riseZ / 196.0);
        }

        // Use the shared field at the boundary and the measured ground wherever the full window fits.
        private double sampledSlope(int x, int z) {

            int localX = x & 15;
            int localZ = z & 15;
            int edge = Math.min(Math.min(localX, 15 - localX), Math.min(localZ, 15 - localZ));
            if (edge >= 3 || sampler == null) {
                return SurfaceSlopes.local(heights, localX, localZ);
            }

            if (padded == null) {
                padded = fieldHeights(sampler, x & ~15, z & ~15);
            }

            double field = centredSlope(padded, localX, localZ);
            if (edge == 0) {
                return field;
            }

            if (anchored == null) {
                anchored = anchoredHeights();
            }

            // Blend angles over three blocks, then return the rise/run used by surface rules.
            double ground = centredSlope(anchored, localX, localZ);
            if (ground == field) {
                return field;
            }

            double angle = Math.atan(field);
            return Math.tan(angle + (Math.atan(ground) - angle) * (edge / 3.0));
        }

        private int[] anchoredHeights() {

            int[] result = new int[22 * 22];
            for (int z = 0; z < 22; z++) {
                int localZ = Math.clamp(z - 3, 0, 15);
                for (int x = 0; x < 22; x++) {
                    int localX = Math.clamp(x - 3, 0, 15);
                    int i = z * 22 + x;
                    int anchor = (localZ + 3) * 22 + localX + 3;
                    // Beyond the edge, continue the field's rise from the nearest real height.
                    result[i] = heights[localZ * 16 + localX] + (padded[i] - padded[anchor]);
                }
            }

            return result;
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
                slopes[i] = sampledSlope(x, z);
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
     * Interpolates the rise exceeded or met in at least three directions at each corner.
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
            case ENCLOSURE -> hollow(x, z);
            case RIVER_INFLUENCE -> riverInfluence(x, z);
            case VALLEY_INFLUENCE -> valleyInfluence(x, z);
            case LAKE_INFLUENCE -> lakeInfluence(x, z);
        };
    }

    public double riverInfluence(int x, int z) {

        if (rivers == null) {
            rivers = new double[256];
            Arrays.fill(rivers, Double.NaN);
        }

        return influence(rivers, "rivers", x, z);
    }

    public double valleyInfluence(int x, int z) {

        if (valleys == null) {
            valleys = new double[256];
            Arrays.fill(valleys, Double.NaN);
        }

        return influence(valleys, "valleys", x, z);
    }

    public double lakeInfluence(int x, int z) {

        if (lakes == null) {
            lakes = new double[256];
            Arrays.fill(lakes, Double.NaN);
        }

        int i = index(x, z);
        if (Double.isNaN(lakes[i])) {
            lakes[i] = TerrainMasks.lakeStrength(signals(x, z));
        }

        return lakes[i];
    }

    private double influence(double[] values, String mask, int x, int z) {

        int i = index(x, z);
        if (Double.isNaN(values[i])) {
            values[i] = TerrainMasks.mask(mask, signals(x, z));
        }

        return values[i];
    }

    private TerrainSignals signals(int x, int z) {

        // All three freshwater conditions share the current column's climate sample.
        int i = index(x, z);
        if (signalIndex != i) {
            columnSignals = TerrainSignals.sample(sampler, x, z);
            signalIndex = i;
        }

        return columnSignals;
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
            hollows[i] = enclosure(rises);
        }
    }

    static double enclosure(double[] rises) {

        Arrays.sort(rises);
        return rises[1];
    }

    private static double interpolate(double[] values, int x, int z) {

        double u = (x & 15) / 16.0;
        double v = (z & 15) / 16.0;
        return (values[0] * (1 - u) + values[1] * u) * (1 - v) + (values[2] * (1 - u) + values[3] * u) * v;
    }
}
