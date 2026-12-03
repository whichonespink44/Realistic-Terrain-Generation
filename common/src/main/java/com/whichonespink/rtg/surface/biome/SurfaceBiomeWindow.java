package com.whichonespink.rtg.surface.biome;

import java.util.function.BiFunction;

/**
 * Memoizes natural surface-biome IDs within a rectangular block window for one painting call.
 *
 * <p>The caller supplies the exact cell size over which its lookup is constant. The first query in a cell
 * provides that cell's answer, so a larger cell is only valid when the lookup guarantees that equivalence.
 * Coordinates outside the window are rejected, and negative coordinates use floor division.
 */
public final class SurfaceBiomeWindow {

    private final int cell, minX, minZ, width, depth;
    private final String[] biomes;
    private final BiFunction<Integer, Integer, String> lookup;

    public SurfaceBiomeWindow(int x, int z, int size, int cell, BiFunction<Integer, Integer, String> lookup) {

        if (cell < 1 || size < 1) {
            throw new IllegalArgumentException("Positive window and cell sizes required");
        }

        this.cell = cell;
        this.minX = Math.floorDiv(x, cell);
        this.minZ = Math.floorDiv(z, cell);
        width = Math.floorDiv(x + size - 1, cell) - minX + 1;
        depth = Math.floorDiv(z + size - 1, cell) - minZ + 1;
        biomes = new String[width * depth];
        this.lookup = lookup;
    }

    public String get(int x, int z) {

        int ix = Math.floorDiv(x, cell) - minX, iz = Math.floorDiv(z, cell) - minZ;
        if (ix < 0 || ix >= width || iz < 0 || iz >= depth) {
            throw new IllegalArgumentException("Outside paint window");
        }

        int i = iz * width + ix;
        String b = biomes[i];
        if (b == null) {
            biomes[i] = b = lookup.apply(x, z);
        }

        return b;
    }
}
