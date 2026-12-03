package com.whichonespink.rtg.generation.noise;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.CubicSpline;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks preparation size hints and ownership of the histories that supply them.
 *
 * <p>Fixtures cover count limits, separate terrain and climate histories, worker isolation and
 * router identity. Weak-reference invalidation is exercised directly without relying on garbage
 * collection timing. Hook checks verify how completed preparation contributes updated hints.</p>
 */
public final class DensityPreparationSizingTest {

    @GameTest
    public void sizingAndOwnership(GameTestHelper test) throws Exception {

        String[] switches = {"rtg.disableDensityGraphMapping", "rtg.disableDensityWrapperCache",
            "rtg.disableTemporaryDensityWrappers", "rtg.disableDensityHashRelease", "rtg.disableDirectSplines"};
        Map<String, String> saved = new HashMap<>();
        for (String key : switches) {
            saved.put(key, System.getProperty(key));
            System.clearProperty(key);
        }

        try {
            isolation();
            counts();
            tierCapacities();
            ownership(test);
        }
        finally {
            for (var entry : saved.entrySet()) {
                if (entry.getValue() == null) {
                    System.clearProperty(entry.getKey());
                }
                else {
                    System.setProperty(entry.getKey(), entry.getValue());
                }
            }
        }

        test.succeed();
    }

    private static void isolation() throws Exception {

        NoiseRouter router = router();
        var terrain = DensityPreparationSizing.forRouter(router);
        var climate = DensityPreparationSizing.forClimateRouter(router);
        check(terrain != climate && terrain == DensityPreparationSizing.forRouter(router)
            && climate == DensityPreparationSizing.forClimateRouter(router), "Separate reusable scope histories");
        AtomicReference<DensityPreparationSizing> worker = new AtomicReference<>();
        Thread thread = new Thread(new Lookup(router, worker));
        thread.start();
        thread.join();
        check(worker.get() != null && worker.get() != terrain, "Worker histories are isolated");
        check(DensityPreparationSizing.forRouter(router()) != terrain, "Equal but distinct routers reset history");
        var reset = DensityPreparationSizing.forRouter(router);
        check(reset != terrain && reset.mapped() == 32 && reset.wrappers() == 16, "Returning router starts fresh");
        Field field = DensityPreparationSizing.class.getDeclaredField("router");
        field.setAccessible(true);
        var reference = (WeakReference<?>) field.get(reset);
        check(reference.get() == router, "Router is held weakly");
        reference.clear();
        check(DensityPreparationSizing.forRouter(router) != reset, "Cleared reference resets hints without GC timing");
    }

    private static void counts() {

        var sizes = DensityPreparationSizing.forRouter(router());
        var mapper = new DensityGraphMapper(DensityPreparationSizingTest::identity, true, false);
        var cache = new DensityWrapperCache();
        sizes.record(mapper, cache);
        check(sizes.wrappers() == 16 && sizes.hashes() == 16 && sizes.mapped() == 32
            && sizes.splines() == 32 && sizes.adaptedSplines() == 32, "Empty counts retain allocation floors");
        for (int i = 0; i < 65537; i++) {
            mapper.apply(new DensityFunctions.Spline(CubicSpline.constant(i)));
            DensityFunction expression = DensityFunctions.add(DensityFunctions.yClampedGradient(0, 10, 0, i),
                DensityFunctions.constant(0.125));
            cache.computeIfAbsent(expression, DensityPreparationSizingTest::identity);
            if (i == 63 || i == 65534 || i == 65535 || i == 65536) {
                sizes.record(mapper, cache);
                int count = Math.min(i + 1, 65536);
                check(sizes.mapped() == count && sizes.splines() == 32 && sizes.adaptedSplines() == 32,
                    "Mapper count, constant spline floors and ceiling at " + (i + 1));
                check(sizes.wrappers() == count && sizes.hashes() == count,
                    "Wrapper and hash count and ceiling at " + (i + 1));
            }
        }

        sizes.record(new DensityGraphMapper(DensityPreparationSizingTest::identity, false, false), null);
        check(sizes.wrappers() == 65536 && sizes.hashes() == 65536 && sizes.mapped() == 32,
            "Absent cache preserves previous wrapper hints");
        cache.finishPreparation();
        cache.beginPreparation();
        for (int i = 0; i < 80; i++) {
            cache.put(DensityFunctions.constant(i), DensityFunctions.constant(i));
        }

        for (int i = 0; i < 40; i++) {
            cache.computeIfAbsent(DensityFunctions.add(DensityFunctions.yClampedGradient(0, 10, 0, i),
                DensityFunctions.constant(0.125)), DensityPreparationSizingTest::identity);
        }

        sizes.recordClimateWrappers(cache);
        check(sizes.wrappers() == 40 && sizes.hashes() == 40, "Climate counts scratch, excluding persistent entries");
        sizes.record(mapper, cache);
        check(sizes.wrappers() == 120, "Terrain counts both wrapper tiers");
        cache.finishPreparation();
    }

    private static void tierCapacities() throws Exception {

        var router = router();
        var sizes = DensityPreparationSizing.forRouter(router);
        var mapper = new DensityGraphMapper(DensityPreparationSizingTest::identity, false, false);
        var cache = new DensityWrapperCache();
        for (int i = 0; i < 1024; i++) {
            cache.computeIfAbsent(DensityFunctions.add(DensityFunctions.yClampedGradient(0, 10, 0, i),
                DensityFunctions.constant(0.125)), DensityPreparationSizingTest::identity);
        }

        for (int i = 0; i < 32; i++) {
            cache.put(DensityFunctions.constant(i), DensityFunctions.constant(i));
        }

        sizes.record(mapper, cache);
        check(sizes.persistentWrappers() == 32 && sizes.temporaryWrappers() == 1024,
            "Uneven wrapper tiers retain independent allocation hints");
        var sized = new DensityWrapperCache(sizes.persistentWrappers(), sizes.hashes(), sizes.temporaryWrappers());
        var previous = new DensityWrapperCache(sizes.wrappers(), sizes.hashes());
        check(persistentCapacity(sized) < persistentCapacity(previous),
            "Scratch entries do not inflate the persistent table");
        for (var entry : cache.entrySet()) {
            sized.computeIfAbsent(entry.getKey(), DensityPreparationSizingTest::identity);
        }

        check(sized.equals(cache), "Independent capacities preserve wrapper contents");
        System.out.println("WRAPPER SIZING: persistent slots " + persistentCapacity(previous) + " -> "
            + persistentCapacity(sized));
        sized.finishPreparation();
        check(sized.temporaryEntries() == 0 && sized.hashEntries() == 0 && sized.persistentEntries() == 32,
            "Independent capacities preserve release and persistent entries");
        System.setProperty("rtg.disableTemporaryDensityWrappers", "true");
        try {
            var unsplit = new DensityWrapperCache(32, 16, 1024);
            for (var entry : cache.entrySet()) {
                unsplit.computeIfAbsent(entry.getKey(), DensityPreparationSizingTest::identity);
            }

            unsplit.finishPreparation();
            check(unsplit.equals(cache), "Unsplit diagnostic retains both tiers");
        }
        finally {
            System.clearProperty("rtg.disableTemporaryDensityWrappers");
        }
    }

    private static int persistentCapacity(DensityWrapperCache cache) throws Exception {

        Field persistent = DensityWrapperCache.class.getDeclaredField("persistent");
        persistent.setAccessible(true);
        Object table = persistent.get(cache);
        Field capacity = table.getClass().getSuperclass().getDeclaredField("n");
        capacity.setAccessible(true);
        return capacity.getInt(table);
    }

    private static void ownership(GameTestHelper test) throws Exception {

        var access = test.getLevel().registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS)
            .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow().value();
        var random = RandomState.create(settings, access.lookupOrThrow(Registries.NOISE), 1234);
        var chunk = new NoiseChunk(4, random, 0, 0, settings.noiseSettings(), Beardifier.EMPTY,
            settings, DensityPreparationSizingTest::fluid, Blender.empty());
        Field wrapped = NoiseChunk.class.getDeclaredField("wrapped");
        wrapped.setAccessible(true);
        var cache = (DensityWrapperCache) wrapped.get(chunk);
        Method hook = null;
        for (Method method : NoiseChunk.class.getDeclaredMethods()) {
            if (method.getName().contains("rtg$climatePreparation") && method.getParameterCount() == 3) {
                hook = method;
            }
        }

        check(hook != null, "Installed climate preparation hook found");
        hook.setAccessible(true);
        NoiseRouter router = router();
        var sizes = DensityPreparationSizing.forClimateRouter(router);
        HookOperation success = new HookOperation(cache, false);
        hook.invoke(chunk, router, List.of(), success);
        check(success.calls == 1 && sizes.wrappers() == 40 && sizes.hashes() == 40,
            "Successful owned scope records before releasing scratch");
        check(cache.temporaryEntries() == 0 && cache.hashEntries() == 0, "Successful scope releases scratch");
        for (boolean nested : new boolean[]{false, true}) {
            if (nested) {
                cache.beginPreparation();
            }

            try {
                hook.invoke(chunk, router, List.of(), new HookOperation(cache, true));
                throw new AssertionError("Expected operation failure");
            }
            catch (InvocationTargetException expected) {
                check(expected.getCause() instanceof IllegalStateException, "Original failure propagates");
            }

            check(sizes.wrappers() == 40 && sizes.hashes() == 40, "Failed scope does not record wrapper counts");
            check((cache.temporaryEntries() > 0) == nested && (cache.hashEntries() > 0) == nested,
                "Only the owning scope releases scratch on failure");
            if (nested) {
                check(!cache.beginPreparation(), "Outer scope remains active after nested failure");
                cache.finishPreparation();
            }
        }
    }

    private static DensityFunction identity(DensityFunction function) {

        return function;
    }

    private static NoiseRouter router() {

        DensityFunction zero = DensityFunctions.zero();
        return new NoiseRouter(zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero, zero,
            zero);
    }

    private static Aquifer.FluidStatus fluid(int x, int y, int z) {

        return new Aquifer.FluidStatus(63, Blocks.WATER.defaultBlockState());
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record Lookup(NoiseRouter router, AtomicReference<DensityPreparationSizing> result) implements Runnable {

        @Override
        public void run() {

            result.set(DensityPreparationSizing.forRouter(router));
        }
    }

    private static final class HookOperation implements Operation<Climate.Sampler> {

        private final DensityWrapperCache cache;
        private final boolean fail;
        private int calls;

        private HookOperation(DensityWrapperCache cache, boolean fail) {

            this.cache = cache;
            this.fail = fail;
        }

        @Override
        public Climate.Sampler call(Object... arguments) {

            calls++;
            check(!cache.beginPreparation(), "Hook opens scope before invoking operation");
            int count = 40;
            if (fail) {
                count = 60;
            }

            for (int i = 0; i < count; i++) {
                cache.computeIfAbsent(DensityFunctions.add(DensityFunctions.yClampedGradient(0, 10, 0, i),
                    DensityFunctions.constant(0.125)), DensityPreparationSizingTest::identity);
            }

            if (fail) {
                throw new IllegalStateException("Test operation failure");
            }

            return null;
        }
    }
}
