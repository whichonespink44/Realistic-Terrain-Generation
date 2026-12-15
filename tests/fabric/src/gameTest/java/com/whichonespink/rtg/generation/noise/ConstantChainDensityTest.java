package com.whichonespink.rtg.generation.noise;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks folded evaluation, native bounds and immediate-child remapping.
 */
public final class ConstantChainDensityTest {

    private static final double[] VALUES = {-0.0, 0.0, Double.MIN_VALUE, -Double.MIN_VALUE,
        0.1, -0.1, Math.nextDown(1.0), Math.nextUp(1.0), 1e16, -1e16, Double.MAX_VALUE};

    @GameTest
    public void arithmeticContract(GameTestHelper test) {

        Leaf leaf = new Leaf(0);
        check(ConstantChainDensity.adapt(leaf) == leaf, "Custom input remains unchanged");
        DensityFunction single = operation(leaf, false, 0.3);
        check(ConstantChainDensity.adapt(single) == single, "Single operation remains unchanged");
        DensityFunction unsupported = DensityFunctions.add(leaf, new Leaf(1));
        check(ConstantChainDensity.adapt(unsupported) == unsupported, "Nonconstant addition remains unchanged");
        double[][] sequences = {{1e16, -1e16, 0.3, -2, 0.2, 3}, {-0.0, -1, 0.0, 2},
            {0.1, 0.3, -0.2, -0.7, 1.1, 0.125}};
        boolean[][] products = {{false, false, true, true, false, true}, {false, true, false, true},
            {true, false, true, false, true, false}};
        // Each pair is the expected scale and offset after another operation.
        double[][][] coefficients = {
            {{1, 0}, {0.3, 0}, {-0.6, -0.0}, {-0.6, 0.2}, {-0.6 * 3, 0.2 * 3}},
            {{-1, 0}, {-1, 0}, {-2, 0}},
            {{0.1, 0.3}, {0.1 * -0.2, 0.3 * -0.2}, {0.1 * -0.2, 0.3 * -0.2 - 0.7},
                {0.1 * -0.2 * 1.1, (0.3 * -0.2 - 0.7) * 1.1},
                {0.1 * -0.2 * 1.1, (0.3 * -0.2 - 0.7) * 1.1 + 0.125}}
        };

        for (int sequence = 0; sequence < sequences.length; sequence++) {
            DensityFunction nativeChain = leaf;
            DensityFunction adapted = leaf;
            DensityFunction expected = leaf;

            for (int i = 0; i < sequences[sequence].length; i++) {
                DensityFunction previousNative = nativeChain;
                DensityFunction previousAdapted = adapted;
                nativeChain = operation(nativeChain, products[sequence][i], sequences[sequence][i]);
                DensityFunction source = operation(adapted, products[sequence][i], sequences[sequence][i]);
                adapted = ConstantChainDensity.adapt(source);
                check((adapted instanceof ConstantChainDensity) == (i > 0), "Chain extension at " + i);
                compare(previousNative, previousAdapted, expected);
                if (i == 0) {
                    expected = nativeChain;
                }
                else {
                    var pair = coefficients[sequence][i - 1];
                    expected = new Folded(leaf, pair[0], pair[1]);
                    remapping(source, adapted, expected);
                    var outer = (DensityFunctions.MulOrAdd) source;
                    int hash = Objects.hash(previousAdapted, outer.argument(), outer.specificType());
                    check(adapted.hashCode() == hash, "Hash preserves mapping identity");
                    check(adapted.equals(ConstantChainDensity.adapt(source)), "Equivalent wrappers compare equal");
                }

                compare(nativeChain, adapted, expected);
            }

            check(ConstantChainDensity.adapt(adapted) == adapted, "Already adapted node remains unchanged");
            try {
                adapted.codec();
                throw new AssertionError("Runtime chain must not be serialized");
            }
            catch (UnsupportedOperationException unsupportedCodec) {

                // Runtime adapters never become saved density resources.
            }
        }

        try {
            ConstantChainDensity.adapt(null);
            throw new AssertionError("Null source must be rejected");
        }
        catch (NullPointerException expected) {

            // Invalid input must not become a valid density result.
        }

        test.succeed();
    }

    private static void remapping(DensityFunction source, DensityFunction adapted, DensityFunction expected) {

        var outer = (DensityFunctions.MulOrAdd) source;
        DensityFunction child = outer.input();
        var inner = operation(new Leaf(-3), true, -2);
        var nested = operation(inner, false, 7);
        for (DensityFunction replacement : new DensityFunction[]{child, new Leaf(10), DensityFunctions.constant(7),
            nested}) {
            var nativeVisitor = new ReplacingVisitor(replacement);
            var adaptedVisitor = new ReplacingVisitor(replacement);
            DensityFunction nativeMapped = source.mapChildren(nativeVisitor);
            DensityFunction adaptedMapped = adapted.mapChildren(adaptedVisitor);
            check(nativeVisitor.visited.size() == 1 && adaptedVisitor.visited.size() == 1,
                "Remapping visits the immediate child once");
            check(nativeVisitor.visited.getFirst() == child && adaptedVisitor.visited.getFirst() == child,
                "Remapping preserves immediate-child identity");
            DensityFunction reference = nativeMapped;
            if (replacement == child) {
                reference = expected;
            }
            else if (replacement == nested) {
                double constant = outer.argument();
                if (outer.specificType() == DensityFunctions.MulOrAdd.Type.MUL) {
                    reference = new Folded(inner, constant, 7 * constant);
                }
                else {
                    reference = new Folded(inner, 1, 7 + constant);
                }
            }

            compare(nativeMapped, adaptedMapped, reference);
        }
    }

    private static DensityFunction operation(DensityFunction child, boolean multiply, double constant) {

        DensityFunctions.MulOrAdd.Type type = DensityFunctions.MulOrAdd.Type.ADD;
        if (multiply) {
            type = DensityFunctions.MulOrAdd.Type.MUL;
        }

        var operation = new DensityFunctions.MulOrAdd(type, child, 0, 0, constant);
        return operation.mapChildren(ConstantChainDensityTest::identity);
    }

    private static DensityFunction identity(DensityFunction function) {

        return function;
    }

    private static void compare(DensityFunction bounds, DensityFunction actual, DensityFunction expected) {

        same(bounds.minValue(), actual.minValue(), "Minimum bound");
        same(bounds.maxValue(), actual.maxValue(), "Maximum bound");
        var samples = new Samples();
        double[] expectedBatch = new double[VALUES.length];
        double[] actualBatch = new double[VALUES.length];
        expected.fillArray(expectedBatch, samples);
        actual.fillArray(actualBatch, samples);
        for (int i = 0; i < VALUES.length; i++) {
            double scalar = expected.compute(samples.forIndex(i));
            same(scalar, actual.compute(samples.forIndex(i)), "Scalar sample " + i);
            same(expectedBatch[i], actualBatch[i], "Batch sample " + i);
            same(scalar, actualBatch[i], "Scalar/batch agreement " + i);
        }
    }

    private static void same(double expected, double actual, String message) {

        check(Double.doubleToRawLongBits(expected) == Double.doubleToRawLongBits(actual), message);
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record Folded(DensityFunction input, double scale,
                          double offset) implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            return input.compute(context) * scale + offset;
        }

        @Override
        public double minValue() {

            return Double.NEGATIVE_INFINITY;
        }

        @Override
        public double maxValue() {

            return Double.POSITIVE_INFINITY;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test input");
        }
    }

    private record Leaf(double offset) implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            if (offset == 0) {
                return VALUES[context.blockX()];
            }

            return VALUES[context.blockX()] + offset;
        }

        @Override
        public double minValue() {

            return -Double.MAX_VALUE + offset;
        }

        @Override
        public double maxValue() {

            return Double.MAX_VALUE + offset;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test input");
        }
    }

    private static final class ReplacingVisitor implements DensityFunction.Visitor {

        private final DensityFunction replacement;
        private final List<DensityFunction> visited = new ArrayList<>();

        private ReplacingVisitor(DensityFunction replacement) {

            this.replacement = replacement;
        }

        @Override
        public DensityFunction apply(DensityFunction function) {

            visited.add(function);
            return replacement;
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
