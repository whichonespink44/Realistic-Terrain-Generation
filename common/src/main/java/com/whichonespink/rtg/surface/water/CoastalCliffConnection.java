package com.whichonespink.rtg.surface.water;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.surface.biome.SurfaceGeography;

/**
 * A surface-build-local connection from cliff columns to existing marine shoreline decisions.
 */
public final class CoastalCliffConnection {

    public static final ThreadLocal<CoastalCliffConnection> CURRENT = new ThreadLocal<>();
    private final SurfaceGeography geography;
    private final Climate.Sampler sampler;
    private final int seaLevel;
    private Long2DoubleOpenHashMap heights;
    private Long2ByteOpenHashMap shores;
    private Long2ByteOpenHashMap faces;

    public CoastalCliffConnection(SurfaceGeography geography, Climate.Sampler sampler, int seaLevel) {

        this.geography = geography;
        this.sampler = sampler;
        this.seaLevel = seaLevel;
    }

    public boolean connected(int x, int z) {

        if (faces == null) {
            heights = new Long2DoubleOpenHashMap();
            heights.defaultReturnValue(Double.NaN);
            shores = new Long2ByteOpenHashMap();
            faces = new Long2ByteOpenHashMap();
        }

        long key = key(x, z);
        byte saved = faces.get(key);
        if (saved != 0) {
            return saved == 2;
        }

        boolean result = findShore(x, z);
        faces.put(key, (byte) (result ? 2 : 1));
        return result;
    }

    private boolean findShore(int x, int z) {

        double start = height(x, z);
        if (shore(x, z, start)) {
            return true;
        }

        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                double previous = start;
                for (int distance = 4; distance * distance * (dx * dx + dz * dz) <= 32 * 32; distance += 4) {
                    int bx = x + dx * distance;
                    int bz = z + dz * distance;
                    double current = height(bx, bz);
                    if (current > previous + 2 || current < seaLevel - 1) {
                        break;
                    }

                    previous = current;
                    if (shore(bx, bz, current)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private double height(int x, int z) {

        long key = key(x, z);
        double saved = heights.get(key);
        if (!Double.isNaN(saved)) {
            return saved;
        }

        double result = geography.coastalSurfaceHeight(x, z, sampler);
        heights.put(key, result);
        return result;
    }

    private boolean shore(int x, int z, double height) {

        if (height < seaLevel - 1 || height > seaLevel + 7) {
            return false;
        }

        long key = key(x, z);
        byte saved = shores.get(key);
        if (saved != 0) {
            return saved == 2;
        }

        boolean result = geography.connectedShore(x, z, sampler);
        shores.put(key, (byte) (result ? 2 : 1));
        return result;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
