package com.whichonespink.rtg.surface;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.BiPredicate;

/**
 * Fills small enclosed gaps in a horizontal surface-painting mask supplied by its caller.
 * Eight-way connectivity keeps diagonal gaps connected to the surrounding unpainted area.
 *
 * <p>A search stops once its unpainted component exceeds 256 positions. Smaller enclosed components are
 * accepted, and the bounded instance cache remembers both outcomes. The predicate must stay stable for the
 * instance's lifetime. The mask has no world access of its own and isn't shared between painting workers.
 */
public final class SurfacePatchMask {

    private static final int LIMIT = 256, CACHE_LIMIT = 8192;
    private final BiPredicate<Integer, Integer> painted;
    private final Map<Long, Boolean> resolved = new HashMap<>();

    public SurfacePatchMask(BiPredicate<Integer, Integer> painted) {

        this.painted = painted;
    }

    private static long key(int x, int z) {

        return ((long) x << 32) | (z & 0xffffffffL);
    }

    public boolean test(int x, int z) {

        if (painted.test(x, z)) {
            return true;
        }

        long start = key(x, z);
        var known = resolved.get(start);
        if (known != null) {
            return known;
        }

        var visited = new HashSet<Long>();
        var queue = new ArrayDeque<Long>();
        visited.add(start);
        queue.add(start);
        boolean enclosed = true;
        search:
        while (!queue.isEmpty()) {
            long k = queue.removeFirst();
            int px = (int) (k >> 32), pz = (int) k;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }

                    int nx = px + dx, nz = pz + dz;
                    long next = key(nx, nz);
                    if (visited.contains(next) || painted.test(nx, nz)) {
                        continue;
                    }

                    visited.add(next);
                    queue.addLast(next);
                    if (visited.size() > LIMIT) {
                        enclosed = false;
                        break search;
                    }
                }
            }
        }

        // An oversized connected component can't be a fill candidate from any member.
        if (resolved.size() + visited.size() > CACHE_LIMIT) {
            resolved.clear();
        }

        for (long k : visited) {
            resolved.put(k, enclosed);
        }

        return enclosed;
    }
}
