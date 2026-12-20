package com.whichonespink.rtg.surface.biome;

public final class ShorePatchesTest {

    private ShorePatchesTest() {

    }

    public static void verify() {

        check(ShorePatches.beachShare(0, 0) == 0.5, "Equal distance");
        check(ShorePatches.beachShare(0, 12) == 0.84375, "Beach midpoint");
        check(ShorePatches.beachShare(12, 0) == 0.15625, "Rocky midpoint");
        check(ShorePatches.beachShare(7, 7) == 0.5, "Dry ocean midpoint");
        int count = 0;
        int changes = 0;
        for (long seed : new long[]{0, 17, -991}) {
            for (int z = -192; z < 192; z++) {
                boolean previous = ShorePatches.beach(seed, -193, z, 0, 0);
                for (int x = -192; x < 192; x++) {
                    boolean sand = ShorePatches.beach(seed, x, z, 0, 0);
                    check(ShorePatches.beach(seed, x, z, 0, 24), "Rock outside reach");
                    check(!ShorePatches.beach(seed, x, z, 24, 0), "Sand outside reach");
                    check(sand == ShorePatches.beach(seed, x, z, 7, 7), "Ocean changed the patch");
                    check(!sand || ShorePatches.beach(seed, x, z, 0, 12), "Beach influence reversed");
                    check(sand || !ShorePatches.beach(seed, x, z, 12, 0), "Rock influence reversed");
                    if (sand) {
                        count++;
                    }

                    if (sand != previous) {
                        changes++;
                    }

                    previous = sand;
                }
            }
        }

        int total = 3 * 384 * 384;
        check(Math.abs(count - total / 2) < total / 25, "Unbalanced shore patches");
        check(changes < total / 8, "Fragmented shore patches");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
