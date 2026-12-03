package com.whichonespink.rtg.terrain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.terrain.sampling.NativeNoiseCache;

/**
 * Checks native noise interception, coordinate matching and cache scope ownership.
 *
 * <p>Counting probes exercise sampler changes, nested queries, exceptions and separate workers.
 * Raw coordinate bits and noise identity must remain part of the lookup key. The startup switch
 * determines whether interception is installed, so the test checks the mode of the running JVM.</p>
 */
public final class NativeNoiseCacheTest {

    private static final boolean DISABLED = Boolean.getBoolean("rtg.disableNativeNoiseReuse");

    @GameTest
    public void nativeNoiseContract(GameTestHelper test) throws Exception {

        NormalNoise noise = NormalNoise.create(RandomSource.create(1234), -3, 1.0, 0.5);
        boolean intercepted = false;
        for (var method : DensityFunction.NoiseHolder.class.getDeclaredMethods()) {
            if (method.getName().contains("rtg$reuse")) {
                intercepted = true;
            }
        }

        check(intercepted != DISABLED, "Startup plugin installs interception only when enabled");
        matching(noise);
        collisions(noise);
        var probe = new Probe(noise);
        var first = sampler();
        var second = sampler();
        check(NativeNoiseCache.current() == null, "No active table outside nominal height query");
        same(probe.holder.getValue(2, 128, -3), noise.getValue(2, 128, -3));
        NativeNoiseCache.compute(first, probe, 2, -3);
        check(NativeNoiseCache.current() == null, "Normal return restores inactive scope");
        if (!DISABLED) {
            var table = probe.table;
            long epoch = table.epoch();
            NativeNoiseCache.compute(first, probe, 2, -3);
            check(probe.table == table && table.epoch() == epoch, "Same sampler retains worker table and entries");
            check(table.find(noise, 2, 128, -3) >= 0, "Native holder interception populated cache");
            NativeNoiseCache.compute(second, probe, 4, -5);
            check(probe.table == table && table.epoch() == epoch + 1, "Sampler switch rebinds same table");
            check(table.find(noise, 2, 128, -3) < 0, "Sampler switch clears previous answers");
            probe.nested = second;
            NativeNoiseCache.compute(first, probe, 7, -9);
            probe.nested = null;
            check(NativeNoiseCache.current() == null, "Nested evaluation restores inactive outer scope");
        }

        probe.fail = true;
        try {
            NativeNoiseCache.compute(first, probe, 0, 0);
            throw new AssertionError("Expected evaluation failure");
        }
        catch (IllegalStateException expected) {
            check(NativeNoiseCache.current() == null, "Exception restores inactive scope");
        }

        probe.fail = false;
        NativeNoiseCache.compute(first, probe, 0, 0);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        var workerProbe = new Probe(noise);
        Thread worker = new Thread(new Worker(first, workerProbe, failure));
        worker.start();
        worker.join();
        check(failure.get() == null, "Worker completes isolated evaluation");
        if (!DISABLED) {
            check(workerProbe.table != probe.table, "Workers cannot share mutable cache tables");
        }

        long fingerprint = 1;
        for (int x = -12; x <= 12; x++) {
            double expected = noise.getValue(x, 128, -x);
            double actual = NativeNoiseCache.compute(first, probe, x, -x);
            same(expected, actual);
            fingerprint = fingerprint * 31 + Double.doubleToRawLongBits(actual);
        }

        System.out.println("NATIVE NOISE CONTRACT: disabled=" + DISABLED + " fingerprint=" + fingerprint);
        test.succeed();
    }

    private static void matching(NormalNoise noise) {

        var table = new NativeNoiseCache.Table();
        double[] coordinates = {0.0, -0.0, 1.0, Math.nextUp(1.0), -12345.5, Double.POSITIVE_INFINITY,
            Double.longBitsToDouble(0x7ff8000000000001L), Double.longBitsToDouble(0x7ff8000000000002L)};
        for (double x : coordinates) {
            int miss = table.find(noise, x, 2, 3);
            check(miss < 0, "Distinct raw coordinate bits miss");
            table.put(miss, table.epoch(), noise, x, 2, 3, x);
            same(x, table.value(table.find(noise, x, 2, 3)));
            check(table.find(noise, x, 3, 3) < 0 && table.find(noise, x, 2, 4) < 0,
                "All three coordinates participate in matching");
        }

        var other = NormalNoise.create(RandomSource.create(1234), -3, 1.0, 0.5);
        check(table.find(other, 1, 2, 3) < 0, "Equal seeded noises remain separate owners");
        int miss = table.find(noise, 99, 2, 3);
        table.put(miss, table.epoch() + 1, noise, 99, 2, 3, 4);
        check(table.find(noise, 99, 2, 3) < 0, "Stale epoch rejects insertion");
    }

    private static void collisions(NormalNoise noise) {

        var table = new NativeNoiseCache.Table();
        Map<Integer, List<Integer>> sets = new HashMap<>();
        List<Integer> collision = null;
        for (int x = 0; x <= 8192; x++) {
            int miss = table.find(noise, x, 1, 2);
            List<Integer> values = sets.get(miss);
            if (values == null) {
                values = new ArrayList<>();
                sets.put(miss, values);
            }

            values.add(x);
            if (values.size() == 5) {
                collision = values;
                break;
            }
        }

        check(collision != null, "Fixture forces five entries into a four-entry set");
        for (int i = 0; i < 4; i++) {
            int x = collision.get(i);
            table.put(table.find(noise, x, 1, 2), table.epoch(), noise, x, 1, 2, i);
        }

        for (int i = 0; i < 4; i++) {
            same(i, table.value(table.find(noise, collision.get(i), 1, 2)));
        }

        int fifth = collision.get(4);
        table.put(table.find(noise, fifth, 1, 2), table.epoch(), noise, fifth, 1, 2, 4);
        check(table.find(noise, collision.getFirst(), 1, 2) < 0, "Fifth insertion evicts first despite intervening hits");
        int first = collision.getFirst();
        table.put(table.find(noise, first, 1, 2), table.epoch(), noise, first, 1, 2, 0);
        check(table.find(noise, collision.get(1), 1, 2) < 0, "Replacement advances round-robin");
        same(4, table.value(table.find(noise, fifth, 1, 2)));
    }

    private static Climate.Sampler sampler() {

        var zero = DensityFunctions.zero();
        return new Climate.Sampler(zero, zero, zero, zero, zero, zero, List.of());
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void same(double expected, double actual) {

        check(Double.doubleToRawLongBits(expected) == Double.doubleToRawLongBits(actual), "Exact noise result bits");
    }

    private static final class Probe implements DensityFunction.SimpleFunction {

        private final NormalNoise noise;
        private final DensityFunction.NoiseHolder holder;
        private NativeNoiseCache.Table table;
        private Climate.Sampler nested;
        private boolean fail;

        private Probe(NormalNoise noise) {

            this.noise = noise;
            holder = new DensityFunction.NoiseHolder(Holder.direct(noise.parameters()), noise);
        }

        @Override
        public double compute(FunctionContext context) {

            check(context.blockY() == 128, "Nominal height evaluation keeps its fixed Y");
            table = NativeNoiseCache.current();
            check((table == null) == DISABLED, "Startup switch controls active scope");
            if (fail) {
                throw new IllegalStateException("Fixture evaluation failure");
            }

            if (nested != null) {
                var outer = table;
                long epoch = outer.epoch();
                int miss = outer.find(noise, 123, 4, 5);
                var child = new Probe(noise);
                NativeNoiseCache.compute(nested, child, 99, 100);
                check(NativeNoiseCache.current() == outer && child.table == outer, "Nested scope shares worker table");
                check(outer.epoch() != epoch, "Nested sampler change advances epoch");
                outer.put(miss, epoch, noise, 123, 4, 5, 42);
                check(outer.find(noise, 123, 4, 5) < 0, "Outer result cannot publish after nested rebind");
                child.fail = true;
                try {
                    NativeNoiseCache.compute(nested, child, 0, 0);
                    throw new AssertionError("Expected nested failure");
                }
                catch (IllegalStateException expected) {
                    check(NativeNoiseCache.current() == outer, "Nested failure restores active scope");
                }
            }

            if (table != null) {
                int miss = table.find(noise, 555.25, 6, 7);
                if (miss < 0) {
                    table.put(miss, table.epoch(), noise, 555.25, 6, 7, 17);
                }

                same(17, holder.getValue(555.25, 6, 7));
            }

            double x = context.blockX();
            double z = context.blockZ();
            double expected = noise.getValue(x, 128, z);
            double actual = holder.getValue(x, 128, z);
            same(expected, actual);
            same(actual, holder.getValue(x, 128, z));
            return actual;
        }

        @Override
        public double minValue() {

            return -2;
        }

        @Override
        public double maxValue() {

            return 2;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test input");
        }
    }

    private record Worker(Climate.Sampler sampler, Probe probe,
                          AtomicReference<Throwable> failure) implements Runnable {

        @Override
        public void run() {

            try {
                check(NativeNoiseCache.current() == null, "Worker begins outside scope");
                NativeNoiseCache.compute(sampler, probe, 0, 0);
                check(NativeNoiseCache.current() == null, "Worker releases active scope");
            }
            catch (Throwable exception) {
                failure.set(exception);
            }
        }
    }
}
