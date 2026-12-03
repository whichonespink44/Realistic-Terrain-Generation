package com.whichonespink.rtg.generation.noise;

import java.lang.ref.WeakReference;

import net.minecraft.world.level.levelgen.NoiseRouter;

/**
 * Remembers allocation sizes from previous density preparations without retaining their graphs.
 *
 * <p>Separate thread-local hints serve chunk and climate preparation. Each holds bounded counts and a
 * weak reference to the source router. A different router starts with the minimum sizes, and recorded
 * counts affect initial capacity only.
 *
 * <p>Record sizes before DensityWrapperCache releases its temporary tables. Climate preparation only
 * needs new scratch capacities because its persistent wrapper table already exists.
 */
public final class DensityPreparationSizing {

    private static final int MIN_WRAPPER_ENTRIES = 16;
    private static final int MIN_HASH_ENTRIES = 16;
    private static final int MIN_MAPPER_ENTRIES = 32;
    private static final int MAX_EXPECTED_ENTRIES = 65536;
    private static final ThreadLocal<DensityPreparationSizing> PREVIOUS = new ThreadLocal<>();
    private static final ThreadLocal<DensityPreparationSizing> PREVIOUS_CLIMATE = new ThreadLocal<>();
    private final WeakReference<NoiseRouter> router;
    private int wrappers = MIN_WRAPPER_ENTRIES;
    private int persistentWrappers = MIN_WRAPPER_ENTRIES;
    private int temporaryWrappers = MIN_WRAPPER_ENTRIES;
    private int hashes = MIN_HASH_ENTRIES;
    private int mapped = MIN_MAPPER_ENTRIES;
    private int splines = MIN_MAPPER_ENTRIES;
    private int adaptedSplines = MIN_MAPPER_ENTRIES;

    private DensityPreparationSizing(NoiseRouter router) {

        this.router = new WeakReference<>(router);
    }

    public static DensityPreparationSizing forRouter(NoiseRouter router) {

        return forRouter(router, PREVIOUS);
    }

    public static DensityPreparationSizing forClimateRouter(NoiseRouter router) {

        return forRouter(router, PREVIOUS_CLIMATE);
    }

    private static DensityPreparationSizing forRouter(NoiseRouter router,
                                                      ThreadLocal<DensityPreparationSizing> previous) {

        // Each scope retains bounded counts and a weak router reference, never prepared graphs.
        DensityPreparationSizing sizes = previous.get();
        if (sizes == null || sizes.router.get() != router) {
            sizes = new DensityPreparationSizing(router);
            previous.set(sizes);
        }

        return sizes;
    }

    public int wrappers() {

        return wrappers;
    }

    public int persistentWrappers() {

        return persistentWrappers;
    }

    public int temporaryWrappers() {

        return temporaryWrappers;
    }

    public int hashes() {

        return hashes;
    }

    public int mapped() {

        return mapped;
    }

    public int splines() {

        return splines;
    }

    public int adaptedSplines() {

        return adaptedSplines;
    }

    public void record(DensityGraphMapper mapper, DensityWrapperCache cache) {

        recordMapper(mapper);
        if (cache != null) {
            wrappers = Math.clamp(cache.size(), MIN_WRAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
            persistentWrappers = Math.clamp(cache.persistentEntries(), MIN_WRAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
            temporaryWrappers = Math.clamp(cache.temporaryEntries(), MIN_WRAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
            hashes = Math.clamp(cache.hashEntries(), MIN_HASH_ENTRIES, MAX_EXPECTED_ENTRIES);
        }
    }

    public void recordMapper(DensityGraphMapper mapper) {

        mapped = Math.clamp(mapper.preparedEntries(), MIN_MAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
        splines = Math.clamp(mapper.splineEntries(), MIN_MAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
        adaptedSplines = Math.clamp(mapper.adaptedSplineEntries(), MIN_MAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
    }

    public void recordClimateWrappers(DensityWrapperCache cache) {

        // Climate only rebuilds scratch tables. Persistent wrappers keep their existing capacity.
        wrappers = Math.clamp(cache.temporaryEntries(), MIN_WRAPPER_ENTRIES, MAX_EXPECTED_ENTRIES);
        hashes = Math.clamp(cache.hashEntries(), MIN_HASH_ENTRIES, MAX_EXPECTED_ENTRIES);
    }

}
