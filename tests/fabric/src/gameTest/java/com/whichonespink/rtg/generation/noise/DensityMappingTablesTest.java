package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks cleared mapping-table reuse, worker ownership and native preparation completion.
 *
 * <p>Runtime fixtures compare pooled and unpooled climate and columns, then force constructor and
 * climate failures. Failed preparations must leave no borrowed storage in either idle pool.
 */
public final class DensityMappingTablesTest {

    @GameTest
    public void lifecycle(GameTestHelper test) throws Exception {

        run(test.getLevel());
        test.succeed();
    }

    public static void run(ServerLevel level) throws Exception {

        String option = System.getProperty("rtg.disableDensityTableReuse");
        System.clearProperty("rtg.disableDensityTableReuse");
        try {
            storage();
            runtime(level);
        }
        finally {
            pool(false).remove();
            pool(true).remove();
            if (option == null) {
                System.clearProperty("rtg.disableDensityTableReuse");
            }
            else {
                System.setProperty("rtg.disableDensityTableReuse", option);
            }
        }
    }

    private static void storage() throws Exception {

        pool(false).remove();
        pool(true).remove();
        var outer = DensityMappingTables.forChunk(32, 32);
        check(pool(false).get() == null, "Borrowed tables have no idle owner");
        var value = DensityFunctions.constant(7);
        outer.mapped.put(value, value);
        var inner = DensityMappingTables.forChunk(32, 32);
        var climate = DensityMappingTables.forClimate(32, 32);
        check(inner != outer && climate != outer && climate != inner, "Nested and climate tables are separate");
        inner.release();
        climate.release();
        check(outer.mapped.get(value) == value, "Nested release leaves outer contents intact");
        outer.release();
        check(pool(false).get() == inner, "At most one idle pair is retained");
        check(outer.mapped.isEmpty() && inner.mapped.isEmpty(), "Returned maps are cleared");
        check(pool(true).get() == climate, "Climate has its own idle pair");
        var next = DensityMappingTables.forChunk(32, 32);
        check(next == inner && next.mapped.isEmpty(), "Next preparation reuses empty storage");
        AtomicReference<Throwable> problem = new AtomicReference<>();
        Thread worker = new Thread(new Worker(next, problem));
        worker.start();
        worker.join();
        check(problem.get() == null, "Worker isolation and wrong-owner return checks");
        next.release();
        Field owner = DensityMappingTables.class.getDeclaredField("owner");
        owner.setAccessible(true);
        check(owner.get(next) == null, "Idle storage doesn't retain its worker");
        pool(false).remove();
        var oversized = DensityMappingTables.forChunk(65537, 32);
        oversized.release();
        check(pool(false).get() == null, "Oversized initial table is discarded");
        var grown = DensityMappingTables.forChunk(32, 32);
        for (int i = 0; i < 65537; i++) {
            var key = DensityFunctions.constant(i);
            grown.mapped.put(key, key);
        }

        grown.release();
        check(pool(false).get() == null, "Oversized grown table is discarded");
        var failed = DensityMappingTables.forChunk(32, 32);
        failed.mapped.put(value, value);
        var fresh = DensityMappingTables.forChunk(32, 32);
        check(fresh != failed && fresh.mapped.isEmpty(), "Abandoned preparation isn't reused");
        fresh.release();
        var standalone = new DensityGraphMapper(DensityMappingTablesTest::identity, false, true);
        var mapped = standalone.apply(value);
        standalone.close();
        check(standalone.apply(value) == mapped, "Standalone mapper lifecycle is unchanged");
        var sizes = DensityPreparationSizing.forRouter(router(value));
        var scoped = DensityGraphMapper.forChunk(DensityMappingTablesTest::identity, false, true, sizes);
        scoped.apply(value);
        scoped.close();
        scoped.close();
        try {
            scoped.apply(value);
            throw new AssertionError("Closed scoped mapper must not use another preparation's tables");
        }
        catch (IllegalStateException expected) {
            check(pool(false).get().mapped.isEmpty(), "Closed mapper leaves idle storage untouched");
        }
    }

    private static void runtime(ServerLevel level) throws Exception {

        var access = level.registryAccess();
        var settings = access.lookupOrThrow(Registries.NOISE_SETTINGS)
            .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow().value();
        var random = RandomState.create(settings, access.lookupOrThrow(Registries.NOISE), 1234);
        pool(false).remove();
        pool(true).remove();
        System.setProperty("rtg.disableDensityTableReuse", "true");
        var baseline = chunk(random, settings);
        var expectedClimate = climate(baseline, random.router(), settings);
        var generator = level.getChunkSource().getGenerator();
        var column = generator.getBaseColumn(-37, 81, level, random);
        check(pool(false).get() == null && pool(true).get() == null, "Diagnostic switch bypasses both pools");
        System.clearProperty("rtg.disableDensityTableReuse");
        for (int iteration = 0; iteration < 3; iteration++) {
            var prepared = chunk(random, settings);
            var idle = pool(false).get();
            check(idle != null && idle.mapped.isEmpty() && idle.splines.isEmpty(),
                "Constructor returns cleared storage after its final mapping call");
            var actual = climate(prepared, random.router(), settings);
            var climateIdle = pool(true).get();
            check(climateIdle != null && climateIdle.mapped.isEmpty() && climateIdle.splines.isEmpty(),
                "Climate returns cleared storage after all six fields");
            for (int x = -2; x <= 2; x++) {
                for (int y = -16; y < 80; y += 7) {
                    check(actual.sample(x, y, -x).equals(expectedClimate.sample(x, y, -x)), "Exact climate after reuse");
                }
            }

            var generated = generator.getBaseColumn(-37, 81, level, random);
            for (int y = level.getMinY(); y < level.getMaxY(); y++) {
                check(generated.getBlock(y).equals(column.getBlock(y)), "Exact generated column after reuse");
            }
        }

        var working = chunk(random, settings);
        pool(true).remove();
        try {
            climate(working, router(new FailingDensity()), settings);
            throw new AssertionError("Expected climate mapping failure");
        }
        catch (InvocationTargetException expected) {
            check(expected.getCause() instanceof IllegalStateException, "Climate failure propagates");
        }

        check(pool(true).get() == null, "Failed climate preparation returns no live tables");
        climate(working, random.router(), settings);
        check(pool(true).get() != null && pool(true).get().mapped.isEmpty(), "Climate recovers after failure");
        Field router = RandomState.class.getDeclaredField("router");
        router.setAccessible(true);
        var original = random.router();
        pool(false).remove();
        try {
            router.set(random, router(new FailingDensity()));
            chunk(random, settings);
            throw new AssertionError("Expected constructor mapping failure");
        }
        catch (IllegalStateException expected) {
            check(pool(false).get() == null, "Failed constructor returns no live tables");
        }
        finally {
            router.set(random, original);
        }

        chunk(random, settings);
        check(pool(false).get() != null && pool(false).get().mapped.isEmpty(), "Constructor recovers after failure");
    }

    private static NoiseChunk chunk(RandomState random, NoiseGeneratorSettings settings) {

        return new NoiseChunk(4, random, 0, 0, settings.noiseSettings(), Beardifier.EMPTY,
            settings, DensityMappingTablesTest::fluid, Blender.empty());
    }

    private static Climate.Sampler climate(NoiseChunk chunk, NoiseRouter router, NoiseGeneratorSettings settings)
        throws Exception {

        var method = NoiseChunk.class.getDeclaredMethod("cachedClimateSampler", NoiseRouter.class, List.class);
        method.setAccessible(true);
        return (Climate.Sampler) method.invoke(chunk, router, settings.spawnTarget());
    }

    private static Aquifer.FluidStatus fluid(int x, int y, int z) {

        return new Aquifer.FluidStatus(63, Blocks.WATER.defaultBlockState());
    }

    @SuppressWarnings("unchecked")
    private static ThreadLocal<DensityMappingTables> pool(boolean climate) throws Exception {

        String name = "CHUNK";
        if (climate) {
            name = "CLIMATE";
        }

        Field field = DensityMappingTables.class.getDeclaredField(name);
        field.setAccessible(true);
        return (ThreadLocal<DensityMappingTables>) field.get(null);
    }

    private static NoiseRouter router(DensityFunction value) {

        return new NoiseRouter(value, value, value, value, value, value, value, value, value, value, value,
            value, value, value, value);
    }

    private static DensityFunction identity(DensityFunction value) {

        return value;
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record Worker(DensityMappingTables outer, AtomicReference<Throwable> problem) implements Runnable {

        @Override
        public void run() {

            try {
                check(pool(false).get() == null, "Worker starts with an independent pool");
                try {
                    outer.release();
                    throw new AssertionError("Foreign return must fail");
                }
                catch (IllegalStateException expected) {
                    check(pool(false).get() == null, "Foreign return installs no storage");
                }
            }
            catch (Throwable failure) {
                problem.set(failure);
            }
        }
    }

    private record FailingDensity() implements DensityFunction.SimpleFunction {

        @Override
        public DensityFunction mapChildren(Visitor visitor) {

            throw new IllegalStateException("Mapping fixture failure");
        }

        @Override
        public double compute(FunctionContext context) {

            return 0;
        }

        @Override
        public double minValue() {

            return 0;
        }

        @Override
        public double maxValue() {

            return 0;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test fixture");
        }
    }
}
