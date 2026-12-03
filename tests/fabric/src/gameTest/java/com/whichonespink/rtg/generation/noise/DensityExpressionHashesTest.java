package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import it.unimi.dsi.fastutil.Hash;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.terrain.noise.ValleyRiverDensity;

/**
 * Checks expression hashing and wrapper identity across preparation lifetimes.
 *
 * <p>Fixtures exercise temporary storage, hash release, late lookups and diagnostic-switch timing.
 * Custom density functions retain their own hashing behaviour. Runtime checks complement the
 * isolated cache cases, and all changed system properties are restored afterwards.</p>
 */
public final class DensityExpressionHashesTest {

    private static final String TEMP = "rtg.disableTemporaryDensityWrappers";
    private static final String RELEASE = "rtg.disableDensityHashRelease";
    private static final String WRAPPERS = "rtg.disableDensityWrapperCache";
    private static final String GRAPH = "rtg.disableDensityGraphMapping";
    private static final String REUSE = "rtg.disableDensityPreparationReuse";

    @GameTest
    public void hashesAndLifetimes(GameTestHelper test) throws Exception {

        Map<String, String> saved = new HashMap<>();
        for (String key : new String[]{TEMP, RELEASE, WRAPPERS, GRAPH, REUSE, "rtg.disableDensityHashTableReuse", "rtg.disableTemporaryWrapperTableReuse"}) {
            saved.put(key, System.getProperty(key));
            System.clearProperty(key);
        }

        try {
            for (boolean splitOff : new boolean[]{false, true}) {
                for (boolean retain : new boolean[]{false, true}) {
                    System.setProperty(TEMP, Boolean.toString(splitOff));
                    System.setProperty(RELEASE, Boolean.toString(retain));
                    lifecycle(splitOff, retain);
                    holderLifetimes(splitOff);
                    unchangedDensityLifetimes(splitOff);
                    hashing(retain);
                }
            }

            System.clearProperty(TEMP);
            System.clearProperty(RELEASE);
            switchTiming();
            mutations();
            runtime(test);
            System.clearProperty(GRAPH);
            System.clearProperty(RELEASE);
            System.setProperty("rtg.disableDensityHashTableReuse", "true");
            System.setProperty("rtg.disableTemporaryWrapperTableReuse", "true");
            runtime(test);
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

    private static void unchangedDensityLifetimes(boolean splitOff) {

        DensityFunction[] functions = {
            new ValleyRiverDensity(1024, false).seeded(1234),
            new ValleyRiverDensity(1024, true).seeded(1234),
            expression().abs()
        };
        for (DensityFunction function : functions) {
            var cache = new DensityWrapperCache();
            check(cache.computeIfAbsent(function, DensityExpressionHashesTest::identity) == function,
                "Unchanged density preserves exact identity during preparation");
            check(cache.temporaryEntries() == (splitOff ? 0 : 1), "Unchanged density uses selected storage tier");
            cache.finishPreparation();
            check(cache.containsKey(function) == splitOff, "Unchanged density lookup released after preparation");
            check(cache.computeIfAbsent(function, DensityExpressionHashesTest::identity) == function,
                "Late unchanged density lookup preserves identity");
            cache.beginPreparation();
            cache.finishPreparation();
            check(cache.get(function) == function, "Late density lookup remains persistent");

            var replacement = new Leaf(101, 0);
            cache = new DensityWrapperCache();
            cache.computeIfAbsent(function, new Factory(replacement));
            cache.finishPreparation();
            check(cache.get(function) == replacement, "Replacement density remains persistent");
            cache = new DensityWrapperCache();
            cache.computeIfAbsent(function, DensityExpressionHashesTest::identity);
            cache.put(function, replacement);
            cache.finishPreparation();
            check(cache.get(function) == replacement, "Explicit density write remains persistent");
        }
    }

    private static void holderLifetimes(boolean splitOff) {

        var child = DensityFunctions.cacheOnce(expression());
        var holder = new DensityFunctions.HolderHolder(Holder.direct(child));
        var cache = new DensityWrapperCache();
        check(cache.computeIfAbsent(holder, DensityExpressionHashesTest::unwrapHolder) == child,
            "Direct holder returns the exact prepared child");
        check(cache.temporaryEntries() == (splitOff ? 0 : 1), "Holder lookup respects temporary switch");
        cache.finishPreparation();
        check(cache.containsKey(holder) == splitOff, "Preparation releases direct-holder bookkeeping only");
        check(cache.computeIfAbsent(holder, DensityExpressionHashesTest::unwrapHolder) == child,
            "Late holder lookup preserves child identity");
        cache.beginPreparation();
        cache.finishPreparation();
        check(cache.get(holder) == child, "Late holder lookup remains persistent");

        var replacement = new Leaf(99, 0);
        cache = new DensityWrapperCache();
        cache.computeIfAbsent(holder, new Factory(replacement));
        cache.finishPreparation();
        check(cache.get(holder) == replacement, "Unexpected holder replacement remains persistent");

        cache = new DensityWrapperCache();
        cache.computeIfAbsent(holder, DensityExpressionHashesTest::unwrapHolder);
        cache.put(holder, replacement);
        cache.finishPreparation();
        check(cache.get(holder) == replacement, "Explicit holder write replaces temporary mapping");
    }

    private static DensityFunction unwrapHolder(DensityFunction function) {

        return ((DensityFunctions.HolderHolder) function).function().value();
    }

    private static DensityFunction expression() {

        return DensityFunctions.add(new Leaf(1, 0), new Leaf(2, 0));
    }

    private static DensityFunction identity(DensityFunction value) {

        return value;
    }

    private static void lifecycle(boolean splitOff, boolean retain) {

        var cache = new DensityWrapperCache();
        check(!cache.beginPreparation(4096, 4096), "Initial preparation already owned by constructor");
        var key = expression();
        check(cache.computeIfAbsent(key, DensityExpressionHashesTest::identity) == key, "Identity mapping");
        check(cache.temporaryEntries() == (splitOff ? 0 : 1), "Temporary switch controls storage tier");
        var marker = DensityFunctions.cacheOnce(key);
        var wrapper = new Leaf(3, 0);
        cache.put(marker, wrapper);
        check(cache.hashEntries() > 0, "Preparation memoises native expression hashes");
        cache.finishPreparation();
        check(cache.temporaryEntries() == 0 && cache.containsKey(key) == splitOff, "Temporary lookups released");
        check(cache.get(marker) == wrapper, "Canonical wrapper identity survives preparation");
        check((cache.hashEntries() > 0) == retain, "Hash-release switch preserves its independent behaviour");
        check(cache.beginPreparation(32, 32) && !cache.beginPreparation(2048, 2048), "Reopen and nested ownership");
        check(cache.get(DensityFunctions.cacheOnce(expression())) == wrapper, "Equal late key finds original wrapper");
        cache.finishPreparation();
        var late = expression();
        cache.computeIfAbsent(late, DensityExpressionHashesTest::identity);
        cache.beginPreparation();
        check(cache.computeIfAbsent(expression(), new Factory(wrapper)) == cache.get(late),
            "Late persistent mapping wins over temporary mapping");
        cache.finishPreparation();
    }

    @SuppressWarnings("unchecked")
    private static void hashing(boolean retain) throws Exception {

        var cache = new DensityWrapperCache();
        Field field = DensityWrapperCache.class.getDeclaredField("expressions");
        field.setAccessible(true);
        var hashes = (Hash.Strategy<DensityFunction>) field.get(cache);
        for (DensityFunction value : new DensityFunction[]{expression(),
            DensityFunctions.mul(DensityFunctions.constant(-0.0), new Leaf(4, 17)),
            DensityFunctions.cacheOnce(expression()), DensityFunctions.constant(Double.NaN), new Leaf(7, 0)}) {
            int before = hashes.hashCode(value);
            if (value instanceof Leaf) {
                check(before == value.hashCode(), "Custom functions retain their own hashCode");
            }

            check(hashes.hashCode(value) == before, "Repeated hashing remains stable");
            cache.put(value, value);
            cache.finishPreparation();
            check(hashes.hashCode(value) == before && cache.get(value) == value,
                "Released scratch does not change hashes or lookup");
            check(retain || cache.hashEntries() == 0, "Late lookup does not recreate released scratch");
            cache.beginPreparation();
        }

        var marker = DensityFunctions.cacheOnce(new Leaf(8, 0));
        int offset = hashes.hashCode(marker);
        var zero = DensityFunctions.cacheOnce(new Leaf(8, -offset));
        check(hashes.hashCode(zero) == 0, "Fixture produces zero expression hash");
        int count = cache.hashEntries();
        check(hashes.hashCode(zero) == 0 && cache.hashEntries() == count, "Zero hash retained as a real entry");
        check(hashes.hashCode(expression()) == hashes.hashCode(expression()), "Equal expressions share a hash");
        check(hashes.equals(expression(), expression()) && !hashes.equals(expression(), null)
            && hashes.equals(null, null) && hashes.hashCode(null) == 0, "Equality and null semantics");
    }

    private static void switchTiming() {

        System.clearProperty(TEMP);
        var split = new DensityWrapperCache();
        System.setProperty(TEMP, "true");
        split.computeIfAbsent(expression(), DensityExpressionHashesTest::identity);
        check(split.temporaryEntries() == 1, "Temporary-storage switch is captured at construction");
        var persistent = new DensityWrapperCache();
        System.clearProperty(TEMP);
        persistent.computeIfAbsent(expression(), DensityExpressionHashesTest::identity);
        check(persistent.temporaryEntries() == 0, "Existing unsplit cache retains its mode");
        System.setProperty(RELEASE, "true");
        split.finishPreparation();
        check(split.hashEntries() > 0, "Hash-release switch is read at finish time");
        System.clearProperty(RELEASE);
        split.finishPreparation();
        check(split.hashEntries() == 0, "Later finish honours changed hash-release switch");
    }

    private static void mutations() {

        var cache = new DensityWrapperCache();
        var wrapper = new Leaf(100, 0);
        var factory = new Factory(wrapper);
        for (int i = 0; i < 150; i++) {
            cache.computeIfAbsent(new Leaf(i, 0), factory);
            check(cache.computeIfAbsent(new Leaf(i, 0), factory) == wrapper, "Colliding equal-key lookup");
        }

        check(factory.calls == 150, "Factory only runs on misses through collisions and growth");
        cache.put(null, null);
        check(cache.computeIfAbsent(null, new Factory(null)) == null && cache.containsKey(null), "Stored null retained");
        check(cache.computeIfAbsent(null, factory) == wrapper, "Stored null replaced");
        var key = expression();
        cache.put(key, null);
        cache.computeIfAbsent(key, factory);
        cache.finishPreparation();
        check(cache.get(key) == wrapper, "Explicit candidate stays persistent");
        cache.clear();
        cache.beginPreparation();
        cache.computeIfAbsent(key, DensityExpressionHashesTest::identity);
        var entry = cache.entrySet().iterator().next();
        check(entry.setValue(wrapper) == key, "Map view returns previous value");
        cache.finishPreparation();
        check(cache.get(key) == wrapper, "Map view mutation promotes to persistent storage");
        var iterator = cache.entrySet().iterator();
        iterator.next();
        iterator.remove();
        check(cache.isEmpty(), "Iterator removal updates backing tables");
        cache.beginPreparation();
        cache.computeIfAbsent(key, new EditingFactory(cache, false));
        check(cache.get(key) == key, "Nested writes and resize preserve final mapping");
        cache.clear();
        cache.computeIfAbsent(key, new EditingFactory(cache, true));
        check(cache.get(key) == key && cache.temporaryEntries() == 0,
            "Factory ending preparation promotes result to persistent storage");
        var absent = new Leaf(9999, 0);
        check(cache.computeIfAbsent(absent, new Factory(null)) == null && !cache.containsKey(absent),
            "Null factory result does not insert");
        try {
            cache.computeIfAbsent(absent, DensityExpressionHashesTest::fail);
            throw new AssertionError("Factory exception swallowed");
        }
        catch (IllegalArgumentException expected) {
            check(!cache.containsKey(absent), "Throwing factory leaves absent key absent");
        }
    }

    private static DensityFunction fail(DensityFunction key) {

        throw new IllegalArgumentException("fixture");
    }

    private static void runtime(GameTestHelper test) throws Exception {

        var level = test.getLevel();
        var settings = level.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS)
            .get(Identifier.parse("rtg:baseline_v1/terrain")).orElseThrow();
        var generator = new NoiseBasedChunkGenerator(
            new RtgBiomeSource(new FixedBiomeSource(level.getBiome(BlockPos.ZERO)), settings), settings);
        var random = RandomState.create(settings.value(), level.registryAccess().lookupOrThrow(Registries.NOISE), 1234);
        Field field = NoiseChunk.class.getDeclaredField("wrapped");
        field.setAccessible(true);
        System.setProperty(WRAPPERS, "true");
        var baseline = chunk(random, settings.value());
        check(!(field.get(baseline) instanceof DensityWrapperCache), "Wrapper diagnostic keeps native map");
        var expectedClimate = climate(baseline, random, settings.value());
        var expectedColumn = generator.getBaseColumn(-37, 81, level, random);
        System.clearProperty(WRAPPERS);
        for (boolean retain : new boolean[]{false, true}) {
            System.setProperty(RELEASE, Boolean.toString(retain));
            var prepared = chunk(random, settings.value());
            var cache = (DensityWrapperCache) field.get(prepared);
            check(cache.temporaryEntries() == 0 && (retain || cache.hashEntries() == 0), "Constructor releases scratch");
            Map<DensityFunction, DensityFunction> wrappers = new HashMap<>(cache);
            var climate = climate(prepared, random, settings.value());
            for (var entry : wrappers.entrySet()) {
                check(cache.get(entry.getKey()) == entry.getValue(), "Climate preparation preserves existing wrappers");
            }

            check(cache.temporaryEntries() == 0 && (retain || cache.hashEntries() == 0), "Climate releases scratch");
            for (var entry : cache.entrySet()) {
                boolean unwrappedHolder = entry.getKey() instanceof DensityFunctions.HolderHolder holder
                    && holder.function() instanceof Holder.Direct<?> && holder.function().value() == entry.getValue();
                check(!unwrappedHolder, "Prepared graph releases direct-holder lookup objects");
            }

            for (int x = -2; x <= 2; x++) {
                for (int y = -16; y < 80; y += 7) {
                    check(climate.sample(x, y, -x).equals(expectedClimate.sample(x, y, -x)), "Climate values unchanged");
                }
            }

            var column = generator.getBaseColumn(-37, 81, level, random);
            for (int y = level.getMinY(); y < level.getMaxY(); y++) {
                check(column.getBlock(y).equals(expectedColumn.getBlock(y)), "Generated column unchanged");
            }
        }

        System.setProperty(GRAPH, "true");
        check(!(field.get(chunk(random, settings.value())) instanceof DensityWrapperCache), "Graph diagnostic bypasses cache");
    }

    private static Climate.Sampler climate(NoiseChunk chunk, RandomState random, NoiseGeneratorSettings settings)
        throws Exception {

        var method = NoiseChunk.class.getDeclaredMethod("cachedClimateSampler", NoiseRouter.class, List.class);
        method.setAccessible(true);
        return (Climate.Sampler) method.invoke(chunk, random.router(), settings.spawnTarget());
    }

    private static NoiseChunk chunk(RandomState random, NoiseGeneratorSettings settings) {

        return new NoiseChunk(4, random, 0, 0, settings.noiseSettings(), Beardifier.EMPTY,
            settings, DensityExpressionHashesTest::fluid, Blender.empty());
    }

    private static Aquifer.FluidStatus fluid(int x, int y, int z) {

        return new Aquifer.FluidStatus(63, Blocks.WATER.defaultBlockState());
    }

    private static class Factory implements Function<DensityFunction, DensityFunction> {

        private final DensityFunction result;
        private int calls;

        private Factory(DensityFunction result) {

            this.result = result;
        }

        @Override
        public DensityFunction apply(DensityFunction key) {

            calls++;
            return result;
        }
    }

    private static final class EditingFactory implements Function<DensityFunction, DensityFunction> {

        private final DensityWrapperCache cache;
        private final boolean finish;

        private EditingFactory(DensityWrapperCache cache, boolean finish) {

            this.cache = cache;
            this.finish = finish;
        }

        @Override
        public DensityFunction apply(DensityFunction key) {

            if (finish) {
                cache.finishPreparation();
            }
            else {
                for (int i = 0; i < 200; i++) {
                    cache.put(new Leaf(i, 0), key);
                }
            }

            return key;
        }
    }

    private record Leaf(int id, int hash) implements DensityFunction.SimpleFunction {

        @Override
        public int hashCode() {

            return hash;
        }

        @Override
        public double compute(FunctionContext context) {

            return id;
        }

        @Override
        public double minValue() {

            return -100;
        }

        @Override
        public double maxValue() {

            return 100;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException();
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
