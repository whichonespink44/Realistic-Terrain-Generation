package com.whichonespink.rtg.generation.noise;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks density graph mapping, shared identities and optional adapters.
 *
 * <p>Recording visitors verify repeated-child handling and spline reuse. Every combination of
 * adapter switches is checked with and without column handling, comparing mapped results with
 * the original density functions. System properties are restored after the test.</p>
 */
public final class DensityGraphMapperTest {

    private static final String[] SWITCHES = {"rtg.disableDirectSplines", "rtg.disableConstantChains",
        "rtg.disableDensityScratchReuse"};

    @GameTest
    public void mappingContract(GameTestHelper test) {

        Map<String, String> saved = new HashMap<>();
        for (String key : SWITCHES) {
            saved.put(key, System.getProperty(key));
        }

        try {
            identities();
            splines();
            constants();
            for (int mask = 0; mask < 8; mask++) {
                for (int i = 0; i < SWITCHES.length; i++) {
                    System.setProperty(SWITCHES[i], Boolean.toString((mask & (1 << i)) != 0));
                }

                adapters(mask, false);
                adapters(mask, true);
            }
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

    private static void identities() {

        Leaf first = new Leaf(1);
        Leaf equal = new Leaf(1);
        DensityFunction root = DensityFunctions.add(first, equal);
        RecordingVisitor visitor = new RecordingVisitor();
        DensityGraphMapper mapper = new DensityGraphMapper(visitor, false, true);
        DensityFunction result = mapper.apply(root);
        check(visitor.visited.size() == 3 && visitor.visited.get(0) == first
            && visitor.visited.get(1) == equal, "Identity lookup and child-before-parent order");
        check(mapper.apply(root) == result && mapper.apply(result) == result
            && visitor.visited.size() == 3, "Sources and prepared outputs are reused");
        check(mapper.preparedEntries() == 4, "Three sources and one rebuilt output");
        DensityGraphMapper other = new DensityGraphMapper(visitor, false, true, 32, 32, 32);
        check(other.apply(root) != result && other.preparedEntries() == mapper.preparedEntries(),
            "Independent preparations with equivalent constructor defaults");
        RecordingVisitor repeated = new RecordingVisitor();
        DensityGraphMapper shared = new DensityGraphMapper(repeated, false, false);
        DensityFunction sharedRoot = DensityFunctions.add(first, first);
        DensityFunction sharedResult = shared.apply(sharedRoot);
        check(repeated.visited.size() == 2, "Shared child visited once");
        shared.apply(sharedResult);
        check(repeated.visited.size() == 3, "Output reuse is opt-in");
    }

    private static void splines() {

        Leaf outer = new Leaf(1);
        Leaf inner = new Leaf(2);
        var child = CubicSpline.builder(new DensityFunctions.Spline.Coordinate(inner))
            .addPoint(-1, -2).addPoint(1, 3).build();
        var source = CubicSpline.builder(new DensityFunctions.Spline.Coordinate(outer))
            .addPoint(-1, child).addPoint(1, child).build();
        RecordingVisitor visitor = new RecordingVisitor();
        DensityGraphMapper mapper = new DensityGraphMapper(visitor, false, false);
        var result = (DensityFunctions.Spline) mapper.apply(new DensityFunctions.Spline(source));
        check(visitor.visited.get(0) == outer && visitor.visited.get(1) == inner,
            "Spline coordinate is mapped before its child coordinates");
        var multi = (CubicSpline.Multipoint<DensityFunctions.Spline.Coordinate>) result.spline();
        check(multi.values().get(0) == multi.values().get(1) && mapper.splineEntries() == 2,
            "Shared spline subtree is mapped once without storing its constants");
        compare(new DensityFunctions.Spline(source), result);

    }

    private static void constants() {

        RecordingVisitor visitor = new RecordingVisitor();
        DensityGraphMapper mapper = new DensityGraphMapper(visitor, false, true);
        for (float value : new float[]{-0.0f, 0.0f, -2.5f, 7.0f}) {
            var constant = CubicSpline.<DensityFunctions.Spline.Coordinate>constant(value);
            var source = new DensityFunctions.Spline(constant);
            int visits = visitor.visited.size();
            var result = (DensityFunctions.Spline) mapper.apply(source);
            check(result.spline() == constant, "Constant spline retains its exact identity");
            check(mapper.splineEntries() == 0, "Constant spline needs no mapping entry");
            check(visitor.visited.size() == visits + 1, "Constant density wrapper still visits the delegate");
            check(mapper.apply(source) == result && mapper.apply(result) == result
                && visitor.visited.size() == visits + 1, "Constant wrapper preserves source and output reuse");
            compare(source, result);
        }

        Leaf coordinate = new Leaf(1);
        var negativeZero = CubicSpline.<DensityFunctions.Spline.Coordinate>constant(-0.0f);
        var source = new DensityFunctions.Spline(CubicSpline.builder(new DensityFunctions.Spline.Coordinate(coordinate))
            .addPoint(-1, negativeZero).addPoint(1, negativeZero).build());
        var result = (DensityFunctions.Spline) mapper.apply(source);
        var multi = (CubicSpline.Multipoint<DensityFunctions.Spline.Coordinate>) result.spline();
        check(multi.values().get(0) == negativeZero && multi.values().get(1) == negativeZero,
            "Repeated constant children retain their shared identity");
        check(mapper.splineEntries() == 1, "Only the nonconstant spline occupies the mapping table");
        check(Double.doubleToRawLongBits(source.minValue()) == Double.doubleToRawLongBits(result.minValue())
                && Double.doubleToRawLongBits(source.maxValue()) == Double.doubleToRawLongBits(result.maxValue()),
            "Constant-child spline bounds remain exact");
        compare(source, result);
    }

    private static void adapters(int mask, boolean columns) {

        Leaf leaf = new Leaf(1);
        var spline = new DensityFunctions.Spline(CubicSpline.builder(new DensityFunctions.Spline.Coordinate(leaf))
            .addPoint(-1, -2).addPoint(1, 3).build());
        DensityFunction chain = DensityFunctions.add(DensityFunctions.mul(leaf, DensityFunctions.constant(0.3)),
            DensityFunctions.constant(0.2));
        DensityFunction addition = DensityFunctions.add(leaf, new Leaf(2));
        DensityFunction[] sources = {spline, chain, addition, new ExactHorizontalCache(leaf)};
        Class<?>[] adapters = {DirectSplineDensity.class, ConstantChainDensity.class,
            ScratchAdditionDensity.class, ChunkHorizontalCache.class};
        DensityGraphMapper mapper = new DensityGraphMapper(new RecordingVisitor(), columns, true);
        for (int i = 0; i < sources.length; i++) {
            DensityFunction mapped = mapper.apply(sources[i]);
            boolean enabled = columns && (i == 3 || (mask & (1 << i)) == 0);
            check(adapters[i].isInstance(mapped) == enabled, "Adapter switch " + i + " in combination " + mask);
            compare(sources[i], mapped);
        }

        check((mapper.adaptedSplineEntries() > 0) == (columns && (mask & 1) == 0),
            "Spline preparation follows the direct-spline switch");
    }

    private static void compare(DensityFunction source, DensityFunction result) {

        Samples samples = new Samples();
        double[] expected = new double[16];
        double[] actual = new double[16];
        source.fillArray(expected, samples);
        result.fillArray(actual, samples);
        for (int i = 0; i < expected.length; i++) {
            check(Double.doubleToRawLongBits(expected[i]) == Double.doubleToRawLongBits(actual[i]),
                "Exact batch result at " + i);
            check(Double.doubleToRawLongBits(source.compute(samples.forIndex(i)))
                == Double.doubleToRawLongBits(result.compute(samples.forIndex(i))), "Exact scalar result at " + i);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class RecordingVisitor implements DensityFunction.Visitor {

        private final List<DensityFunction> visited = new ArrayList<>();

        @Override
        public DensityFunction apply(DensityFunction function) {

            visited.add(function);
            return function;
        }
    }

    private record Leaf(int offset) implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            return (context.blockX() - 8) * 0.13 + offset * 0.1;
        }

        @Override
        public double minValue() {

            return -1000;
        }

        @Override
        public double maxValue() {

            return 1000;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test fixture");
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
