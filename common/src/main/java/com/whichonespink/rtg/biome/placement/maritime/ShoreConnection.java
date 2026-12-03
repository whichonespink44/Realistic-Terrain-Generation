package com.whichonespink.rtg.biome.placement.maritime;

import java.util.function.BiPredicate;
import java.util.function.IntBinaryOperator;

/**
 * Checks for an open marine approach from a potential shore using eight bounded rays. The caller classifies
 * relative block offsets as shore, shallow marine water, ocean or blocked. The origin must be shore, and a
 * successful ray must reach water nearby, continue through water and encounter at least one ocean sample.
 *
 * <p>Probes advance in four-block coordinate steps, including diagonal directions. This is a sampled coastal
 * continuity test, not a flood fill or a guarantee about every intervening block. No world or sampler is owned
 * here. The caller supplies classification without recursively asking for final biome placement.
 *
 * <p>An optional cheap marine predicate can reject rays before height-based classification. It must be a
 * necessary condition for marine water, including shallow water. Returning false for a valid marine sample
 * can prevent the full probe from finding a connection.
 */
public final class ShoreConnection {

    public static final int BLOCKED = 0, SHORE = 1, OCEAN = 2, SHALLOW_WATER = 3;

    private ShoreConnection() {

    }

    public static boolean connected(IntBinaryOperator sample) {

        return connected(sample, (x, z) -> true);
    }

    /**
     * possibleOcean is a necessary marine condition. False must rule out both ocean and shallow marine water.
     */
    public static boolean connected(IntBinaryOperator sample, BiPredicate<Integer, Integer> possibleOcean) {

        if (sample.applyAsInt(0, 0) != SHORE) {
            return false;
        }

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                // Reject inland rays with a cheap necessary marine condition before evaluating heights.
                // Check possible water entry within 32 blocks and the endpoint of its continuing-water probe.
                boolean possible = false;
                for (int distance = 4; Math.hypot(dx * distance, dz * distance) <= 32; distance += 4) {
                    if (possibleOcean.test(dx * distance, dz * distance) && possibleOcean.test(dx * (distance + 32),
                        dz * (distance + 32))) {
                        possible = true;
                        break;
                    }
                }

                if (!possible) {
                    continue;
                }

                for (int distance = 4; Math.hypot(dx * distance, dz * distance) <= 32; distance += 4) {
                    int kind = sample.applyAsInt(dx * distance, dz * distance);
                    if (kind == BLOCKED) {
                        break;
                    }

                    if (kind == OCEAN || kind == SHALLOW_WATER) {

                        // Require water continuing offshore, without skipping intervening land or freshwater.
                        boolean open = true;
                        boolean reachesDepth = kind == OCEAN;
                        for (int extra = 4; extra <= 32; extra += 4) {
                            int water = sample.applyAsInt(dx * (distance + extra), dz * (distance + extra));
                            if (water != OCEAN && water != SHALLOW_WATER) {
                                open = false;
                                break;
                            }

                            reachesDepth |= water == OCEAN;
                        }

                        if (open && reachesDepth) {
                            return true;
                        }

                        break;
                    }
                }
            }
        }

        return false;
    }
}
