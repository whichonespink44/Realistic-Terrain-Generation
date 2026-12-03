package com.whichonespink.rtg.generation.noise;

import java.util.IdentityHashMap;

import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Reuses cleared identity tables between completed density preparations on the same worker.
 *
 * <p>Terrain and climate each retain at most one bounded pair of idle tables per worker. Borrowing
 * removes the pair from its pool, so nested preparations can't share live entries. Failed preparations
 * can discard their borrowed tables without leaving graphs or active leases in a thread-local cache.
 * Only successful method completion returns storage, after every key and value has been cleared.
 */
final class DensityMappingTables {

    private static final int MAX_MAPPED_ENTRIES = 65536;
    private static final int MAX_SPLINE_ENTRIES = 8192;
    private static final ThreadLocal<DensityMappingTables> CHUNK = new ThreadLocal<>();
    private static final ThreadLocal<DensityMappingTables> CLIMATE = new ThreadLocal<>();
    final IdentityHashMap<DensityFunction, DensityFunction> mapped;
    final IdentityHashMap<CubicSpline<DensityFunctions.Spline.Coordinate>,
        CubicSpline<DensityFunctions.Spline.Coordinate>> splines;
    private final ThreadLocal<DensityMappingTables> pool;
    private Thread owner;
    private int mappedCapacityHint;
    private int splineCapacityHint;

    private DensityMappingTables(ThreadLocal<DensityMappingTables> pool, int entries, int splineEntries) {

        this.pool = pool;
        mapped = new IdentityHashMap<>(entries);
        splines = new IdentityHashMap<>(splineEntries);
    }

    static DensityMappingTables forChunk(int entries, int splineEntries) {

        return acquire(CHUNK, entries, splineEntries);
    }

    static DensityMappingTables forClimate(int entries, int splineEntries) {

        return acquire(CLIMATE, entries, splineEntries);
    }

    private static DensityMappingTables acquire(ThreadLocal<DensityMappingTables> pool, int entries,
                                                int splineEntries) {

        DensityMappingTables tables = pool.get();
        pool.remove();
        if (tables == null) {
            tables = new DensityMappingTables(pool, entries, splineEntries);
        }

        tables.owner = Thread.currentThread();
        tables.mappedCapacityHint = Math.max(tables.mappedCapacityHint, entries);
        tables.splineCapacityHint = Math.max(tables.splineCapacityHint, splineEntries);
        return tables;
    }

    void release() {

        if (owner != Thread.currentThread()) {
            throw new IllegalStateException("Density mapping tables must be returned by their owning thread");
        }

        mappedCapacityHint = Math.max(mappedCapacityHint, mapped.size());
        splineCapacityHint = Math.max(splineCapacityHint, splines.size());
        mapped.clear();
        splines.clear();
        owner = null;
        if (mappedCapacityHint <= MAX_MAPPED_ENTRIES && splineCapacityHint <= MAX_SPLINE_ENTRIES
            && pool.get() == null) {
            pool.set(this);
        }
    }
}
