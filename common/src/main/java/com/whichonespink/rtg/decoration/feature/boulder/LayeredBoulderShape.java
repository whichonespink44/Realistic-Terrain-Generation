package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.Random;

/**
 * Builds column heights for slab-based boulders in integer half-block units.
 *
 * <p>The base footprint can lose a few corners. Successive layers grow from the centre through adjacent
 * cells supported by the previous layer, with a randomized bias and tapering target area. Thin terminal
 * arms are trimmed from upper ledges while retaining the central column.
 *
 * <p>The result contains heights only. SlabBoulders and SubmergedRockPlacement choose materials,
 * validate world positions and turn these columns into slab states.
 */
public final class LayeredBoulderShape {

    /**
     * Returns solid column heights in half-block units. Adjacent layers grow through shared faces.
     */
    public static int[][] create(int width, int depth, int height, Random random) {

        if (width < 1 || width > 7 || depth < 1 || depth > 7 || height < 1 || height > 14) {
            throw new IllegalArgumentException();
        }

        int[][] out = new int[width][depth];
        boolean[][] previous = new boolean[width][depth];
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < depth; z++) {
                previous[x][z] = true;
            }
        }

        // Trim a few corners, never all four from a 3x3 footprint (which would make a cross).
        if (width >= 3 && depth >= 3) {
            int removed = 0;
            for (int[] p : new int[][]{{0, 0}, {width - 1, 0}, {0, depth - 1}, {width - 1, depth - 1}}) {
                if (removed < 2 && random.nextBoolean()) {
                    previous[p[0]][p[1]] = false;
                    removed++;
                }
            }
        }

        int cx = width / 2, cz = depth / 2;
        double biasX = (width - 1) * .5 + (random.nextDouble() - .5) * .7,
            biasZ = (depth - 1) * .5 + (random.nextDouble() - .5) * .7;
        int area = 0;
        for (var row : previous) {
            for (boolean cell : row) {
                if (cell) {
                    area++;
                }
            }
        }

        for (int layer = 1; layer <= height; layer++) {
            boolean[][] current = new boolean[width][depth];
            int target = area;
            if (layer != 1) {
                target = Math.max(1, (int) Math.round(area * (1 - .7 * (layer - 1) / (double) height)));
            }

            if (layer == 1) {
                current = previous;
            }
            else {
                current[cx][cz] = true;
                int count = 1;
                while (count < target) {
                    int bestX = -1, bestZ = -1;
                    double best = -Double.MAX_VALUE;
                    for (int x = 0; x < width; x++) {
                        for (int z = 0; z < depth; z++) {
                            if (previous[x][z] && !current[x][z]) {
                                int neighbors = neighbors(current, x, z);
                                if (neighbors == 0) {
                                    continue;
                                }

                                double score = neighbors * 3 - Math.pow(x - biasX, 2)
                                    - Math.pow(z - biasZ, 2) + random.nextDouble() * .8;
                                if (score > best) {
                                    best = score;
                                    bestX = x;
                                    bestZ = z;
                                }
                            }
                        }
                    }

                    if (bestX < 0) {
                        break;
                    }

                    current[bestX][bestZ] = true;
                    count++;
                }

                // Trim thin terminal arms on upper ledges while retaining the central supporting column.
                if (width > 2 && depth > 2) {
                    for (int x = 0; x < width; x++) {
                        for (int z = 0; z < depth; z++) {
                            if (current[x][z] && (x != cx || z != cz) && neighbors(current, x, z) < 2) {
                                current[x][z] = false;
                            }
                        }
                    }
                }
            }

            for (int x = 0; x < width; x++) {
                for (int z = 0; z < depth; z++) {
                    if (current[x][z]) {
                        out[x][z] = layer;
                    }
                }
            }

            previous = current;
        }

        return out;
    }

    private static int neighbors(boolean[][] a, int x, int z) {

        int n = 0;
        if (x > 0 && a[x - 1][z]) {
            n++;
        }

        if (x + 1 < a.length && a[x + 1][z]) {
            n++;
        }

        if (z > 0 && a[x][z - 1]) {
            n++;
        }

        if (z + 1 < a[0].length && a[x][z + 1]) {
            n++;
        }

        return n;
    }

    private LayeredBoulderShape() {

    }
}
