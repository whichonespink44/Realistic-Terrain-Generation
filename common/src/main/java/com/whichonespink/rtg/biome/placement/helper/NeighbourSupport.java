package com.whichonespink.rtg.biome.placement.helper;

/**
 * Tests whether supporting points on a three-by-three grid span an area rather than just a line.
 * Woodland host voting uses this to distinguish area support from a thin strip of matching neighbours.
 *
 * <p>The low nine bits encode grid positions in x-then-z order, with the centre at bit four. A mask has
 * interior support when it contains any three non-collinear points. This doesn't require connected points,
 * a filled rectangle or support at the centre. Results for all masks are computed once and stored in a table.
 */
public final class NeighbourSupport {

    private static final boolean[] INTERIORS = interiors();

    public static boolean hasInterior(int mask) {

        return INTERIORS[mask & 511];
    }

    private static boolean[] interiors() {

        boolean[] result = new boolean[512];
        for (int mask = 0; mask < result.length; mask++) {
            result[mask] = spansArea(mask);
        }

        return result;
    }

    private static boolean spansArea(int mask) {

        for (int a = 0; a < 9; a++) {
            if ((mask & (1 << a)) == 0) {
                continue;
            }

            for (int b = a + 1; b < 9; b++) {
                if ((mask & (1 << b)) == 0) {
                    continue;
                }

                for (int c = b + 1; c < 9; c++) {
                    if ((mask & (1 << c)) == 0) {
                        continue;
                    }

                    int cross = (b / 3 - a / 3) * (c % 3 - a % 3)
                        - (b % 3 - a % 3) * (c / 3 - a / 3);
                    if (cross != 0) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private NeighbourSupport() {

    }
}
