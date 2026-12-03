package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks native addition adaptation and reusable batch buffers.
 *
 * <p>Fixtures compare evaluation and visitor behaviour, then exercise nested calls, exact buffer
 * sizes and retention limits. Failure checks guard buffer recovery, and worker checks ensure
 * scratch pools aren't shared across threads. The previous thread-local pool is restored.</p>
 */
public final class ScratchAdditionDensityTest {

    @GameTest
    public void batchStorageContract(GameTestHelper test) throws Exception {

        ThreadLocal<?> local = poolLocal();
        Object previous = local.get();
        local.remove();
        try {
            evaluation();
            nesting();
            retention();
            failures();
            Object mainPool = local.get();
            AtomicReference<Object> workerPool = new AtomicReference<>();
            Thread worker = new Thread(new PoolLookup(local, workerPool));
            worker.start();
            worker.join();
            check(workerPool.get() != null && workerPool.get() != mainPool, "Worker pools are isolated");
        }
        finally {
            restore(local, previous);
        }

        test.succeed();
    }

    private static void evaluation() {

        Leaf first = new Leaf(1);
        Leaf second = new Leaf(-2);
        DensityFunction nativeAddition = DensityFunctions.add(first, second);
        DensityFunction adapted = ScratchAdditionDensity.adapt(nativeAddition);
        check(adapted instanceof ScratchAdditionDensity, "Fixture uses the native addition adapter");
        for (int length : new int[]{0, 1, 17, 4096, 4097}) {
            compare(nativeAddition, adapted, length);
        }

        second.partial = true;
        compare(nativeAddition, adapted, 17);
        check(ScratchAdditionDensity.adapt(first) == first, "Custom input is unchanged");
        DensityFunction multiplication = DensityFunctions.mul(first, second);
        check(ScratchAdditionDensity.adapt(multiplication) == multiplication, "Multiplication is unchanged");
        DensityFunction constantAddition = DensityFunctions.add(first, DensityFunctions.constant(2));
        check(ScratchAdditionDensity.adapt(constantAddition) == constantAddition, "Constant addition is unchanged");
        for (boolean constants : new boolean[]{false, true}) {
            var expectedVisitor = new MappingVisitor(constants);
            var actualVisitor = new MappingVisitor(constants);
            DensityFunction expected = nativeAddition.mapChildren(expectedVisitor);
            DensityFunction actual = adapted.mapChildren(actualVisitor);
            check(expectedVisitor.seen.equals(List.of(first, second))
                && actualVisitor.seen.equals(List.of(first, second)), "Remapping visits left then right");
            compare(expected, actual, 17);
            if (constants) {
                check(!(actual instanceof ScratchAdditionDensity), "Native constant specialisation is preserved");
            }
        }
    }

    private static void nesting() throws Exception {

        poolLocal().remove();
        List<Leaf> leaves = new ArrayList<>();
        Leaf last = new Leaf(12);
        leaves.add(last);
        DensityFunction nativeTree = last;
        DensityFunction adaptedTree = last;
        for (int i = 11; i >= 0; i--) {
            Leaf leaf = new Leaf(i);
            leaves.add(leaf);
            nativeTree = DensityFunctions.add(leaf, nativeTree);
            adaptedTree = ScratchAdditionDensity.adapt(DensityFunctions.add(leaf, adaptedTree));
        }

        compare(nativeTree, adaptedTree, 17);
        var arrays = new IdentityHashMap<double[], Boolean>();
        for (Leaf leaf : leaves) {
            check(arrays.put(leaf.lastArray, Boolean.TRUE) == null, "Nested calls never borrow active buffers");
        }

        check(idleCount() == 8, "Deep nesting retains at most eight buffers");
        compare(nativeTree, adaptedTree, 17);
    }

    private static void retention() throws Exception {

        poolLocal().remove();
        Leaf right = new Leaf(2);
        DensityFunction addition = ScratchAdditionDensity.adapt(DensityFunctions.add(new Leaf(1), right));
        addition.fillArray(new double[4096], new Samples());
        double[] retained = right.lastArray;
        addition.fillArray(new double[4096], new Samples());
        check(right.lastArray == retained && idleCount() == 1, "4096-entry buffer is reused");
        addition.fillArray(new double[4097], new Samples());
        double[] oversized = right.lastArray;
        addition.fillArray(new double[4097], new Samples());
        check(right.lastArray != oversized && idleCount() == 1, "Oversized buffers are not retained");
        addition.fillArray(new double[3], new Samples());
        check(right.lastArray.length == 3 && idleCount() == 2, "Buffers must match the requested length exactly");
        right.partial = true;
        double[] actual = new double[4096];
        addition.fillArray(actual, new Samples());
        check(right.lastArray == retained, "Partial-fill check uses a previously populated buffer");
        double[] expected = new double[4096];
        DensityFunctions.add(new Leaf(1), right).fillArray(expected, new Samples());
        equal(expected, actual);
    }

    private static void failures() throws Exception {

        poolLocal().remove();
        Leaf left = new Leaf(1);
        Leaf right = new Leaf(2);
        DensityFunction nativeAddition = DensityFunctions.add(left, right);
        DensityFunction adapted = ScratchAdditionDensity.adapt(nativeAddition);
        for (boolean leftFails : new boolean[]{true, false}) {
            left.fail = leftFails;
            right.fail = !leftFails;
            int previousRightCalls = right.calls;
            double[] expected = failure(nativeAddition);
            int nativeRightCalls = right.calls - previousRightCalls;
            previousRightCalls = right.calls;
            double[] actual = failure(adapted);
            check(right.calls - previousRightCalls == nativeRightCalls, "Failure preserves evaluation order");
            equal(expected, actual);
            check(idleCount() == (leftFails ? 0 : 1), "Only acquired buffers are released on failure");
        }

        left.fail = false;
        right.fail = false;
        right.partial = true;
        compare(nativeAddition, adapted, 17);
    }

    private static double[] failure(DensityFunction function) {

        double[] values = new double[17];
        Arrays.fill(values, 123);
        try {
            function.fillArray(values, new Samples());
            throw new AssertionError("Expected evaluation failure");
        }
        catch (IllegalStateException expected) {
            return values;
        }
    }

    private static void compare(DensityFunction expected, DensityFunction actual, int length) {

        same(expected.minValue(), actual.minValue());
        same(expected.maxValue(), actual.maxValue());
        var samples = new Samples();
        double[] expectedValues = new double[length];
        double[] actualValues = new double[length];
        Arrays.fill(expectedValues, 123);
        Arrays.fill(actualValues, 123);
        expected.fillArray(expectedValues, samples);
        actual.fillArray(actualValues, samples);
        equal(expectedValues, actualValues);
        for (int i = 0; i < length; i++) {
            same(expected.compute(samples.forIndex(i)), actual.compute(samples.forIndex(i)));
        }
    }

    private static void equal(double[] expected, double[] actual) {

        for (int i = 0; i < expected.length; i++) {
            same(expected[i], actual[i]);
        }
    }

    private static void same(double expected, double actual) {

        check(Double.doubleToRawLongBits(expected) == Double.doubleToRawLongBits(actual), "Exact native result");
    }

    private static ThreadLocal<?> poolLocal() throws Exception {

        Field field = ScratchAdditionDensity.class.getDeclaredField("LOCAL");
        field.setAccessible(true);
        return (ThreadLocal<?>) field.get(null);
    }

    private static int idleCount() throws Exception {

        Object pool = poolLocal().get();
        Field field = pool.getClass().getDeclaredField("count");
        field.setAccessible(true);
        return field.getInt(pool);
    }

    @SuppressWarnings("unchecked")
    private static void restore(ThreadLocal<?> local, Object previous) {

        ((ThreadLocal<Object>) local).set(previous);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Leaf implements DensityFunction.SimpleFunction {

        private final double value;
        private boolean partial;
        private boolean fail;
        private double[] lastArray;
        private int calls;

        private Leaf(double value) {

            this.value = value;
        }

        @Override
        public double compute(FunctionContext context) {

            return value + context.blockX() * 0.1;
        }

        @Override
        public void fillArray(double[] values, ContextProvider provider) {

            calls++;
            lastArray = values;
            for (int i = 0; i < values.length; i++) {
                if (!partial || i % 2 == 0) {
                    values[i] = compute(provider.forIndex(i));
                }

                if (fail) {
                    throw new IllegalStateException("Test evaluation failure");
                }
            }
        }

        @Override
        public double minValue() {

            return value - 1000;
        }

        @Override
        public double maxValue() {

            return value + 1000;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test input");
        }
    }

    private static final class MappingVisitor implements DensityFunction.Visitor {

        private final boolean constants;
        private final List<DensityFunction> seen = new ArrayList<>();

        private MappingVisitor(boolean constants) {

            this.constants = constants;
        }

        @Override
        public DensityFunction apply(DensityFunction function) {

            seen.add(function);
            if (constants) {
                return DensityFunctions.constant(seen.size() * 7);
            }

            return new Leaf(seen.size() * 10);
        }
    }

    private record PoolLookup(ThreadLocal<?> local, AtomicReference<Object> result) implements Runnable {

        @Override
        public void run() {

            result.set(local.get());
            local.remove();
        }
    }

    private static final class Samples implements DensityFunction.ContextProvider {

        @Override
        public DensityFunction.FunctionContext forIndex(int index) {

            return new DensityFunction.SinglePointContext(index, 80, 0);
        }

        @Override
        public void fillAllDirectly(double[] values, DensityFunction function) {

            for (int i = 0; i < values.length; i++) {
                values[i] = function.compute(forIndex(i));
            }
        }
    }
}
