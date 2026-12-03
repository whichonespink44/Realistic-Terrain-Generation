package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Checks scoped structure height answers and reusable noise samplers.
 *
 * <p>Fixtures vary query context, coordinates and heightmap type to test invalidation and capacity
 * behaviour. Nested scopes, exceptions and workers must preserve their own answers. Sampler
 * lease checks and runtime column queries exercise reuse with the diagnostic switch restored
 * afterwards.</p>
 */
public final class StructureCachesTest {

    @GameTest
    public void structureCacheContract(GameTestHelper test) throws Exception {

        var level = test.getLevel();
        var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
            .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow();
        var generator = new NoiseBasedChunkGenerator(
            new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings), settings);
        var random = RandomState.create(settings.value(), level.registryAccess().lookupOrThrow(Registries.NOISE), 1234);
        heights(generator, random);
        String key = "rtg.disableStructureNoiseReuse";
        String previous = System.getProperty(key);
        try {
            System.clearProperty(key);
            Object[] arguments;
            try (var scope = StructureHeightCache.open()) {
                generator.getBaseColumn(0, 0, level, random);
                Object entry = idle(scope.noise()).getFirst();
                String[] names = {"count", "random", "x", "z", "noise", "beardifier", "settings", "fluids", "blender"};
                arguments = new Object[names.length];
                for (int i = 0; i < names.length; i++) {
                    arguments[i] = field(entry, names[i]);
                }
            }

            leases(arguments);
            runtime(generator, random, level);
        }
        finally {
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }

        check(StructureHeightCache.current() == null, "All height scopes are released");
        test.succeed();
    }

    private static void heights(NoiseBasedChunkGenerator generator, RandomState random) throws Exception {

        var accessor = new Heights();
        var type = Heightmap.Types.WORLD_SURFACE_WG;
        check(StructureHeightCache.current() == null, "No height scope outside structure operation");
        try (var cache = StructureHeightCache.open()) {
            cache.context(generator, random, accessor);
            for (int x : new int[]{Integer.MIN_VALUE, -1, 0, Integer.MAX_VALUE}) {
                for (int z : new int[]{Integer.MIN_VALUE, -1, 0, Integer.MAX_VALUE}) {
                    for (var map : Heightmap.Types.values()) {
                        cache.put(x, z, map, x ^ z ^ map.ordinal());
                    }
                }
            }

            for (int x : new int[]{Integer.MIN_VALUE, -1, 0, Integer.MAX_VALUE}) {
                for (int z : new int[]{Integer.MIN_VALUE, -1, 0, Integer.MAX_VALUE}) {
                    for (var map : Heightmap.Types.values()) {
                        check(cache.get(x, z, map) == (x ^ z ^ map.ordinal()), "Coordinates and heightmap types stay distinct");
                    }
                }
            }

            cache.put(2, 3, type, 42);
            cache.context(generator, random, accessor);
            check(cache.get(2, 3, type) == 42, "Identical context retains answers");
            var noise = cache.noise();
            accessor.minY++;
            cache.context(generator, random, accessor);
            absent(cache, type);
            cache.put(2, 3, type, 42);
            accessor.height += 16;
            cache.context(generator, random, accessor);
            absent(cache, type);
            cache.put(2, 3, type, 42);
            cache.context(generator, random, new Heights());
            absent(cache, type);
            cache.put(2, 3, type, 42);
            cache.context(null, random, accessor);
            absent(cache, type);
            cache.put(2, 3, type, 42);
            cache.context(null, null, accessor);
            absent(cache, type);
            check(cache.noise() == noise, "Height context changes retain independently matched sampler pool");
            for (int i = 0; i < 2048; i++) {
                cache.put(i, 0, type, i);
            }

            check(cache.get(0, 0, type) == 0 && cache.get(2047, 0, type) == 2047, "Full capacity retains all answers");
            cache.put(2047, 0, type, 9);
            check(cache.get(0, 0, type) == StructureHeightCache.ABSENT && cache.get(2047, 0, type) == 9,
                "Even overwriting at capacity clears before insertion");
            for (int i = 0; i < 20; i++) {
                cache.put(2047, 0, type, i);
            }

            check((int) field(cache, "entries") == 1, "Overwrites below capacity do not consume entries");
            try (var nested = StructureHeightCache.open()) {
                check(StructureHeightCache.current() == nested && nested.get(2047, 0, type) == StructureHeightCache.ABSENT,
                    "Nested structure operations have separate answers");
            }

            check(StructureHeightCache.current() == cache && cache.get(2047, 0, type) == 19, "Outer scope restored");
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread worker = new Thread(new Worker(failure));
            worker.start();
            worker.join();
            check(failure.get() == null && StructureHeightCache.current() == cache, "Worker scopes are isolated");
            try (var ignored = StructureHeightCache.open()) {
                throw new IllegalStateException("Fixture failure");
            }
            catch (IllegalStateException expected) {
                check(StructureHeightCache.current() == cache, "Failure restores outer scope");
            }
        }
    }

    private static void absent(StructureHeightCache cache, Heightmap.Types type) {

        check(cache.get(2, 3, type) == StructureHeightCache.ABSENT, "Changed context invalidates heights");
    }

    private static void leases(Object[] args) throws Exception {

        var factory = new Factory(args);
        var pool = new StructureNoiseCache();
        NoiseChunk first = acquire(args, factory);
        check(!StructureNoiseCache.reusing(first) && idle(pool).isEmpty(), "Outside query uses unpooled construction");
        first.initializeForFirstCellX();
        long nativeAdvance = (long) field(first, "interpolationCounter");
        first.stopInterpolation();
        try (var query = pool.openQuery()) {
            first = acquire(args, factory);
            first.initializeForFirstCellX();
            check((long) field(first, "interpolationCounter") == nativeAdvance, "Fresh sampler retains native counter reset");
            first.stopInterpolation();
            check(!StructureNoiseCache.reusing(first), "Fresh sampler is not marked reused");
            check(acquire(args, factory) != first, "Second acquisition in one query is unpooled");
            query.complete();
        }

        try (var outer = pool.openQuery()) {
            check(acquire(args, factory) == first && StructureNoiseCache.reusing(first), "Completed sampler reused");
            check(idle(pool).isEmpty(), "Borrowed sampler removed from pool");
            long counter = (long) field(first, "interpolationCounter");
            first.initializeForFirstCellX();
            check((long) field(first, "interpolationCounter") == counter + 1 + nativeAdvance,
                "Reused sampler advances scalar cache counter instead of resetting");
            first.stopInterpolation();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread worker = new Thread(new NoiseWorker(first, failure));
            worker.start();
            worker.join();
            check(failure.get() == null && StructureNoiseCache.reusing(first), "Worker cannot inherit active query");
            try (var inner = pool.openQuery()) {
                check(acquire(args, factory) != first, "Nested query cannot borrow active outer sampler");
                inner.complete();
            }

            check(StructureNoiseCache.reusing(first), "Nested close restores outer query");
            outer.complete();
        }

        check(!StructureNoiseCache.reusing(first), "Query does not leak after close");
        var failedPool = new StructureNoiseCache();
        try (var query = failedPool.openQuery()) {
            acquire(args, factory);
            query.complete();
        }

        try (var ignored = failedPool.openQuery()) {
            acquire(args, factory);
            throw new IllegalStateException("Fixture failure");
        }
        catch (IllegalStateException expected) {
            check(idle(failedPool).isEmpty(), "Failed reused sampler is discarded");
        }

        factory.fail = true;
        try (var ignored = failedPool.openQuery()) {
            acquire(args, factory);
            throw new AssertionError("Expected construction failure");
        }
        catch (IllegalStateException expected) {
            check(idle(failedPool).isEmpty(), "Constructor failure never enters pool");
        }

        factory.fail = false;
        for (int i = 0; i < args.length; i++) {
            var isolated = new StructureNoiseCache();
            try (var query = isolated.openQuery()) {
                acquire(args, factory);
                query.complete();
            }

            Object[] changed = args.clone();
            if (changed[i] instanceof Integer value) {
                changed[i] = value + 1;
            }
            else {
                changed[i] = null;
            }

            int calls = factory.calls;
            try (var query = isolated.openQuery()) {
                acquire(changed, factory);
                check(factory.calls == calls + 1, "Every constructor compatibility input participates in matching");
                query.complete();
            }
        }

        Object[] equivalent = args.clone();
        var noise = (NoiseSettings) args[4];
        equivalent[4] = new NoiseSettings(noise.minY(), noise.height(), noise.noiseSizeHorizontal(), noise.noiseSizeVertical());
        int before = factory.calls;
        try (var query = pool.openQuery()) {
            check(acquire(equivalent, factory) == first && factory.calls == before,
                "Equal noise settings match by value and most recently returned compatible sampler wins");
            query.complete();
        }

        var bounded = new StructureNoiseCache();
        for (int i = 0; i < 9; i++) {
            Object[] changed = args.clone();
            changed[2] = i * 4;
            try (var query = bounded.openQuery()) {
                acquire(changed, factory);
                query.complete();
            }
        }

        check(idle(bounded).size() == 8 && (int) field(idle(bounded).getFirst(), "x") == 4,
            "Ninth return evicts oldest idle sampler");
        int calls = factory.calls;
        try (var query = bounded.openQuery()) {
            Object[] changed = args.clone();
            changed[2] = 4;
            acquire(changed, factory);
            check(factory.calls == calls, "Non-evicted sampler remains reusable");
            query.complete();
        }

        check((int) field(idle(bounded).getLast(), "x") == 4, "Return refreshes idle eviction order");
    }

    private static void runtime(NoiseBasedChunkGenerator generator, RandomState random, LevelHeightAccessor level)
        throws Exception {

        try (var cache = StructureHeightCache.open()) {
            for (int x : new int[]{-17, -16, -15, 0, 1, 2, 3, 4, 0}) {
                System.setProperty("rtg.disableStructureNoiseReuse", "true");
                var expected = generator.getBaseColumn(x, 0, level, random);
                System.clearProperty("rtg.disableStructureNoiseReuse");
                var actual = generator.getBaseColumn(x, 0, level, random);
                for (int y = level.getMinY(); y < level.getMaxY(); y++) {
                    check(expected.getBlock(y).equals(actual.getBlock(y)), "Reused interpolation preserves every column block");
                }

                for (var type : Heightmap.Types.values()) {
                    int expectedHeight;
                    try (var ignored = StructureHeightCache.open()) {
                        System.setProperty("rtg.disableStructureNoiseReuse", "true");
                        expectedHeight = generator.getBaseHeight(x, 0, type, level, random);
                    }

                    System.clearProperty("rtg.disableStructureNoiseReuse");
                    int actualHeight = generator.getBaseHeight(x, 0, type, level, random);
                    check(expectedHeight == actualHeight && cache.get(x, 0, type) == actualHeight,
                        "Height mixin stores exact native answer");
                    check(generator.getBaseHeight(x, 0, type, level, random) == actualHeight, "Cached answer unchanged");
                }
            }

            check(!idle(cache.noise()).isEmpty(), "Runtime path actually exercises sampler pool");
        }
    }

    private static NoiseChunk acquire(Object[] args, Operation<NoiseChunk> factory) {

        return StructureNoiseCache.acquire((int) args[0], (RandomState) args[1], (int) args[2], (int) args[3],
            (NoiseSettings) args[4], (DensityFunctions.BeardifierOrMarker) args[5], (NoiseGeneratorSettings) args[6],
            (Aquifer.FluidPicker) args[7], (Blender) args[8], factory);
    }

    private static List<?> idle(StructureNoiseCache pool) throws Exception {

        return (List<?>) field(pool, "available");
    }

    private static Object field(Object target, String name) throws Exception {

        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Factory implements Operation<NoiseChunk> {

        private final Object[] baseline;
        private int calls;
        private boolean fail;

        private Factory(Object[] baseline) {

            this.baseline = baseline;
        }

        @Override
        public NoiseChunk call(Object... ignored) {

            calls++;
            if (fail) {
                throw new IllegalStateException("Fixture constructor failure");
            }

            // Matching tests vary keys independently of the real sampler used as their payload.
            Object[] a = baseline;
            return new NoiseChunk((int) a[0], (RandomState) a[1], (int) a[2], (int) a[3], (NoiseSettings) a[4],
                (DensityFunctions.BeardifierOrMarker) a[5], (NoiseGeneratorSettings) a[6],
                (Aquifer.FluidPicker) a[7], (Blender) a[8]);
        }
    }

    private static final class Heights implements LevelHeightAccessor {

        private int minY = -64;
        private int height = 384;

        @Override
        public int getMinY() {

            return minY;
        }

        @Override
        public int getHeight() {

            return height;
        }
    }

    private record NoiseWorker(NoiseChunk active, AtomicReference<Throwable> failure) implements Runnable {

        @Override
        public void run() {

            try {
                check(!StructureNoiseCache.reusing(active), "Query state is local to its worker");
            }
            catch (Throwable exception) {
                failure.set(exception);
            }
        }
    }

    private record Worker(AtomicReference<Throwable> failure) implements Runnable {

        @Override
        public void run() {

            try {
                check(StructureHeightCache.current() == null, "Worker does not inherit outer scope");
                try (var cache = StructureHeightCache.open()) {
                    check(StructureHeightCache.current() == cache, "Worker owns separate scope");
                }

                check(StructureHeightCache.current() == null, "Worker scope cleaned up");
            }
            catch (Throwable exception) {
                failure.set(exception);
            }
        }
    }
}
