package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedList;

import com.google.common.collect.ImmutableList;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks direct spline adaptation against native spline evaluation.
 *
 * <p>Boundary samples and remapping fixtures protect numeric results and visitor order.
 * Identity assertions verify shared children and immutable data reuse, while mutable or partial
 * lists must be copied. Separate preparations mustn't share adapted coordinate trees.</p>
 */
public final class DirectSplineDensityTest {

    private static final double[] SAMPLES = {-4, -1.5, Math.nextDown(-1.0f), -1,
        Math.nextUp(-1.0f), -0.25, -0.0, 0.0, Math.nextDown(1.0f), 1,
        Math.nextUp(1.0f), Math.nextUp(1.0), 1.5, 4};

    @GameTest
    public void nativeSplineContract(GameTestHelper test) throws Exception {

        var outer = new CoordinateFunction(0);
        var inner = new CoordinateFunction(0.25);
        var child = new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(inner),
            new float[]{-1, 1}, ImmutableList.of(CubicSpline.constant(-2), CubicSpline.constant(3)),
            new float[]{0.7f, -0.4f});
        var source = new DensityFunctions.Spline(
            new CubicSpline.Multipoint<>(new DensityFunctions.Spline.Coordinate(outer),
                new float[]{-1, 1}, ImmutableList.of(child, child), new float[]{-0.3f, 0.8f}));
        var preparation = new DirectSplineDensity.Preparation(32);
        DensityFunction adapted = preparation.adapt(source);
        compare(source, adapted);
        var root = (CubicSpline.Multipoint<?>) spline(adapted);
        check(root.values().get(0) == root.values().get(1), "Shared child remains shared after adaptation");
        check(preparation.size() == 2, "Only non-constant spline identities need adaptation entries");
        check(spline(preparation.adapt(source)) == root && preparation.size() == 2,
            "Repeated adaptation reuses the prepared spline");
        var separate = new DirectSplineDensity.Preparation(32);
        var separateRoot = (CubicSpline.Multipoint<?>) spline(separate.adapt(source));
        check(separateRoot != root && separateRoot.values().get(0) != root.values().get(0),
            "Separate preparations do not share adapted coordinate trees");
        var nativeRoot = (CubicSpline.Multipoint<?>) source.spline();
        check(root.locations() == nativeRoot.locations() && root.derivatives() == nativeRoot.derivatives(),
            "Native knot and derivative arrays are reused");
        var adaptedChild = (CubicSpline.Multipoint<?>) root.values().get(0);
        var nativeChild = (CubicSpline.Multipoint<?>) child;
        check(adaptedChild.values() == nativeChild.values(), "Full immutable constant lists are reused");
        for (int i = 0; i < nativeChild.values().size(); i++) {
            check(adaptedChild.values().get(i) == nativeChild.values().get(i), "Constant nodes are reused");
        }

        remapping(source, adapted, outer, inner);
        lists(outer);
        for (float value : new float[]{-0.0f, 0, -2.5f, 3.75f}) {
            var constant = new DensityFunctions.Spline(CubicSpline.constant(value));
            DensityFunction result = preparation.adapt(constant);
            check(spline(result) == constant.spline(), "Standalone constant is reused");
            compare(constant, result);
            check(preparation.size() == 2, "Standalone constants do not grow the preparation map");
        }

        try {
            adapted.codec();
            throw new AssertionError("Runtime spline must not be serialized");
        }
        catch (UnsupportedOperationException expected) {

            // Runtime adapters never become saved density resources.
        }

        test.succeed();
    }

    private static void remapping(DensityFunction source, DensityFunction adapted,
                                  DensityFunction outer, DensityFunction inner) {

        var nativeVisitor = new RemappingVisitor();
        var adaptedVisitor = new RemappingVisitor();
        DensityFunction nativeMapped = source.mapChildren(nativeVisitor);
        DensityFunction adaptedMapped = adapted.mapChildren(adaptedVisitor);
        check(nativeVisitor.visited.size() == 3 && adaptedVisitor.visited.size() == 3,
            "Remapping visits repeated child coordinates with native multiplicity");
        DensityFunction[] expected = {outer, inner, inner};
        for (int i = 0; i < expected.length; i++) {
            check(nativeVisitor.visited.get(i) == expected[i] && adaptedVisitor.visited.get(i) == expected[i],
                "Coordinate-before-child visitor order at " + i);
        }

        compare(nativeMapped, adaptedMapped);
        check(nativeMapped.minValue() != source.minValue() || nativeMapped.maxValue() != source.maxValue(),
            "Fixture exercises recalculated bounds");
        compare(source, adapted);
    }

    private static void lists(CoordinateFunction function) throws Exception {

        CubicSpline<DensityFunctions.Spline.Coordinate> low = CubicSpline.constant(-2);
        CubicSpline<DensityFunctions.Spline.Coordinate> high = CubicSpline.constant(3);
        var backing = ImmutableList.of(CubicSpline.<DensityFunctions.Spline.Coordinate>constant(99), low, high,
            CubicSpline.<DensityFunctions.Spline.Coordinate>constant(100));
        List<CubicSpline<DensityFunctions.Spline.Coordinate>> partial = backing.subList(1, 3);
        List<CubicSpline<DensityFunctions.Spline.Coordinate>> mutable = new ArrayList<>(partial);
        for (var values : List.of(partial, mutable, new LinkedList<>(partial))) {
            var source = new DensityFunctions.Spline(new CubicSpline.Multipoint<>(
                new DensityFunctions.Spline.Coordinate(function), new float[]{-1, 1}, values,
                new float[]{0.7f, -0.4f}));
            DensityFunction adapted = new DirectSplineDensity.Preparation(32).adapt(source);
            var result = (CubicSpline.Multipoint<?>) spline(adapted);
            check(result.values() != (Object) values, "Partial and mutable lists are copied");
            check(result.values() instanceof ImmutableList<?>, "Adapted child list is immutable");
            check(result.values().get(0) == low && result.values().get(1) == high,
                "Copy preserves constant node identity and order");
            compare(source, adapted);
        }
    }

    private static CubicSpline<?> spline(DensityFunction function) throws Exception {

        Field field = DirectSplineDensity.class.getDeclaredField("spline");
        field.setAccessible(true);
        return (CubicSpline<?>) field.get(function);
    }

    private static void compare(DensityFunction expected, DensityFunction actual) {

        same(expected.minValue(), actual.minValue(), "Minimum bound");
        same(expected.maxValue(), actual.maxValue(), "Maximum bound");
        var provider = new Samples();
        double[] expectedBatch = new double[SAMPLES.length];
        double[] actualBatch = new double[SAMPLES.length];
        expected.fillArray(expectedBatch, provider);
        actual.fillArray(actualBatch, provider);
        for (int i = 0; i < SAMPLES.length; i++) {
            double scalar = expected.compute(provider.forIndex(i));
            same(scalar, actual.compute(provider.forIndex(i)), "Scalar sample " + i);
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

    private record CoordinateFunction(double offset) implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            return SAMPLES[context.blockX()] + offset;
        }

        @Override
        public double minValue() {

            return -4 + offset;
        }

        @Override
        public double maxValue() {

            return 4 + offset;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test coordinate");
        }
    }

    private static final class RemappingVisitor implements DensityFunction.Visitor {

        private final List<DensityFunction> visited = new ArrayList<>();

        @Override
        public DensityFunction apply(DensityFunction function) {

            visited.add(function);
            return new CoordinateFunction(((CoordinateFunction) function).offset() + 8);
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
