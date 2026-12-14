package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Checks exact and chunk horizontal caches with counting density functions.
 *
 * <p>Fixtures cover repeated columns, key collisions, separate expression owners and worker
 * isolation. Remapping must create fresh cache state, and failed evaluations mustn't become
 * cached answers. Chunk storage allocation is also checked on the failure path.</p>
 */
public final class HorizontalCacheTest {

    @GameTest
    public void horizontalContract(GameTestHelper test) throws Exception {

        for (boolean chunk : new boolean[]{false, true}) {
            basics(chunk);
            collisions(chunk);
        }

        int entries = capacity(ExactHorizontalCache.class);
        for (int i = 0; i <= entries; i++) {
            Leaf leaf = new Leaf(i);
            var cache = new ExactHorizontalCache(leaf);
            same(leaf.value(13, -7), cache.compute(point(13, 0, -7)));
            check(leaf.calls == 1, "Colliding expression owners cannot share a cached result");
        }

        workerIsolation();
        mapper();
        runtime(test);
        test.succeed();
    }

    private static DensityFunction cache(Leaf leaf, boolean chunk) {

        if (chunk) {
            return new ChunkHorizontalCache(leaf);
        }

        return new ExactHorizontalCache(leaf);
    }

    private static void basics(boolean chunk) throws Exception {

        Leaf leaf = new Leaf(3);
        DensityFunction cache = cache(leaf, chunk);
        if (chunk) {
            check(field(cache, "keys") == null, "Chunk storage is lazy");
        }

        int[] coordinates = {0, -1, 15, 16, -16, -17, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int x : coordinates) {
            for (int z : coordinates) {
                int before = leaf.calls;
                same(leaf.value(x, z), cache.compute(point(x, 10, z)));
                same(leaf.value(x, z), cache.compute(point(x, 90, z)));
                check(leaf.calls <= before + 1, "Repeated X/Z uses cached value across heights");
            }
        }

        var provider = new Samples();
        double[] values = new double[coordinates.length];
        cache.fillArray(values, provider);
        for (int i = 0; i < values.length; i++) {
            var point = provider.forIndex(i);
            same(leaf.value(point.blockX(), point.blockZ()), values[i]);
        }

        same(leaf.minValue(), cache.minValue());
        same(leaf.maxValue(), cache.maxValue());
        Leaf replacement = new Leaf(-7);
        var visitor = new Replacement(replacement);
        DensityFunction mapped = cache.mapChildren(visitor);
        check(visitor.seen == leaf && visitor.calls == 1 && mapped != cache, "Remapping creates a fresh wrapper");
        same(replacement.value(0, 0), mapped.compute(point(0, 1, 0)));
        check(replacement.calls == 1, "Mapped cache cannot reuse original results");
        same(leaf.value(0, 0), cache.compute(point(0, 1, 0)));
        Leaf other = new Leaf(100);
        DensityFunction otherCache = cache(other, chunk);
        same(other.value(0, 0), otherCache.compute(point(0, 1, 0)));
        same(leaf.value(0, 0), cache.compute(point(0, 1, 0)));
        check(other.calls == 1, "Different expressions are isolated");
        Leaf failing = new Leaf(4);
        failing.fail = true;
        DensityFunction failureCache = cache(failing, chunk);
        try {
            failureCache.compute(point(2, 0, 3));
            throw new AssertionError("Expected source failure");
        }
        catch (IllegalStateException expected) {
            check(failing.calls == 1, "Failure reaches the source once");
        }

        if (chunk) {
            check(field(failureCache, "keys") == null, "Failed first evaluation does not allocate chunk storage");
        }

        failing.fail = false;
        same(failing.value(2, 3), failureCache.compute(point(2, 0, 3)));
        check(failing.calls == 2, "Failed result is not cached");
    }

    private static int capacity(Class<?> type) throws ReflectiveOperationException {

        var entries = type.getDeclaredField("CACHE_ENTRIES");
        entries.setAccessible(true);
        return entries.getInt(null);
    }

    private static void collisions(boolean chunk) throws ReflectiveOperationException {

        Leaf leaf = new Leaf(5);
        DensityFunction cache = cache(leaf, chunk);
        int entries = capacity(cache.getClass());

        // One more distinct column than slots guarantees eviction without reproducing the hash.
        for (int x = 0; x <= entries; x++) {
            same(leaf.value(x, 0), cache.compute(point(x, 0, 0)));
        }

        check(leaf.calls == entries + 1, "Every distinct column reaches the source once");
        int first = -1;
        for (int x = 0; x <= entries; x++) {
            int before = leaf.calls;
            same(leaf.value(x, 0), cache.compute(point(x, 0, 0)));
            if (leaf.calls > before) {
                first = x;
                break;
            }
        }

        check(first >= 0, "At least one column was evicted");
        for (int second = first + 1; second <= entries; second++) {
            same(leaf.value(second, 0), cache.compute(point(second, 0, 0)));
            int before = leaf.calls;
            same(leaf.value(first, 0), cache.compute(point(first, 0, 0)));
            if (leaf.calls == before) {
                continue;
            }

            same(leaf.value(second, 0), cache.compute(point(second, 0, 0)));
            same(leaf.value(first, 0), cache.compute(point(first, 0, 0)));
            check(leaf.calls == before + 3, "Colliding columns evict each other and recompute exactly once");
            return;
        }

        throw new AssertionError("Could not reproduce the column collision");
    }

    private static void workerIsolation() throws Exception {

        Leaf leaf = new Leaf(2);
        DensityFunction cache = new ExactHorizontalCache(leaf);
        var point = point(-17, 0, 16);
        double expected = cache.compute(point);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread worker = new Thread(new Worker(cache, point, expected, failure));
        worker.start();
        worker.join();
        check(failure.get() == null && leaf.calls == 2, "Each worker computes its own first result");
        same(expected, cache.compute(point));
        check(leaf.calls == 2, "Worker evaluation leaves the original worker's entry intact");
    }

    private static void mapper() {

        for (boolean columns : new boolean[]{false, true}) {
            Leaf leaf = new Leaf(2);
            var original = new ExactHorizontalCache(leaf);
            var mapper = new DensityGraphMapper(HorizontalCacheTest::identity, columns, true);
            DensityFunction mapped = mapper.apply(original);
            check((mapped instanceof ChunkHorizontalCache) == columns, "Chunk cache substitution follows mapper mode");
            check(columns || mapped instanceof ExactHorizontalCache, "Disabled substitution retains exact cache");
            same(original.compute(point(-17, 0, 16)), mapped.compute(point(-17, 20, 16)));
            check(mapper.apply(original) == mapped, "Shared source reuses the prepared wrapper");
        }
    }

    private static void runtime(GameTestHelper test) {

        String key = "rtg.disableChunkDensityCache";
        String previous = System.getProperty(key);
        try {
            var level = test.getLevel();
            var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
                .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow();
            var generator = new NoiseBasedChunkGenerator(
                new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings), settings);
            var random = RandomState.create(settings.value(), level.registryAccess().lookupOrThrow(Registries.NOISE), 1234);
            System.setProperty(key, "true");
            var expected = generator.getBaseColumn(-17, 16, level, random);
            System.clearProperty(key);
            var actual = generator.getBaseColumn(-17, 16, level, random);
            for (int y = level.getMinY(); y < level.getMaxY(); y++) {
                check(expected.getBlock(y).equals(actual.getBlock(y)), "Diagnostic bypass preserves generated column");
            }
        }
        finally {
            if (previous == null) {
                System.clearProperty(key);
            }
            else {
                System.setProperty(key, previous);
            }
        }
    }

    private static DensityFunction identity(DensityFunction function) {

        return function;
    }

    private static Object field(Object target, String name) throws Exception {

        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static DensityFunction.FunctionContext point(int x, int y, int z) {

        return new DensityFunction.SinglePointContext(x, y, z);
    }

    private static void same(double expected, double actual) {

        check(Double.doubleToRawLongBits(expected) == Double.doubleToRawLongBits(actual), "Exact horizontal value");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Leaf implements DensityFunction.SimpleFunction {

        private final double offset;
        private int calls;
        private boolean fail;

        private Leaf(double offset) {

            this.offset = offset;
        }

        private double value(int x, int z) {

            return x * 0.25 + z * 0.125 + offset;
        }

        @Override
        public double compute(FunctionContext context) {

            calls++;
            if (fail) {
                throw new IllegalStateException("Test source failure");
            }

            return value(context.blockX(), context.blockZ());
        }

        @Override
        public double minValue() {

            return -1e10;
        }

        @Override
        public double maxValue() {

            return 1e10;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test input");
        }
    }

    private static final class Replacement implements DensityFunction.Visitor {

        private final DensityFunction replacement;
        private DensityFunction seen;
        private int calls;

        private Replacement(DensityFunction replacement) {

            this.replacement = replacement;
        }

        @Override
        public DensityFunction apply(DensityFunction function) {

            calls++;
            seen = function;
            return replacement;
        }
    }

    private record Worker(DensityFunction cache, DensityFunction.FunctionContext point, double expected,
                          AtomicReference<Throwable> failure) implements Runnable {

        @Override
        public void run() {

            try {
                same(expected, cache.compute(point));
                same(expected, cache.compute(point));
            }
            catch (Throwable exception) {
                failure.set(exception);
            }
        }
    }

    private static final class Samples implements DensityFunction.ContextProvider {

        @Override
        public DensityFunction.FunctionContext forIndex(int index) {

            return point(index * 16 - 17, index, -index * 16);
        }

        @Override
        public void fillAllDirectly(double[] values, DensityFunction function) {

            for (int i = 0; i < values.length; i++) {
                values[i] = function.compute(forIndex(i));
            }
        }
    }
}
