package com.whichonespink.rtg.generation.noise;

import java.util.Arrays;
import java.util.Objects;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Evaluates consecutive native constant additions and multiplications without recursive wrappers.
 *
 * <p>DensityGraphMapper builds this runtime adapter from MulOrAdd nodes. Constants are applied from
 * the innermost operation outwards in their original order. They aren't folded together, since that
 * could change floating-point results.
 *
 * <p>The outer node's bounds and mapping child are retained so later visitors still see the native
 * mapping structure. This adapter isn't a serialized density type.
 */
public final class ConstantChainDensity implements DensityFunction {

    private final DensityFunction mappingChild;
    private final double minimum;
    private final double maximum;
    private final DensityFunction input;
    private final double[] constants;
    private final boolean[] multiply;

    private ConstantChainDensity(DensityFunctions.MulOrAdd source, DensityFunction input,
                                 double[] constants, boolean[] multiply) {

        // Preserve visitor identity without retaining the outer native arithmetic node.
        mappingChild = source.input();
        minimum = source.minValue();
        maximum = source.maxValue();
        this.input = input;
        this.constants = constants;
        this.multiply = multiply;
    }

    public static DensityFunction adapt(DensityFunction source) {

        Objects.requireNonNull(source);
        if (!(source instanceof DensityFunctions.MulOrAdd outer)) {
            return source;
        }

        DensityFunction child = outer.input();
        double constant = outer.argument();
        boolean product = outer.specificType() == DensityFunctions.MulOrAdd.Type.MUL;
        if (child instanceof ConstantChainDensity chain) {
            int count = chain.constants.length;
            double[] constants = Arrays.copyOf(chain.constants, count + 1);
            boolean[] multiply = Arrays.copyOf(chain.multiply, count + 1);
            constants[count] = constant;
            multiply[count] = product;
            return new ConstantChainDensity(outer, chain.input, constants, multiply);
        }

        Objects.requireNonNull(child);
        if (!(child instanceof DensityFunctions.MulOrAdd inner)) {
            return source;
        }

        return new ConstantChainDensity(outer, inner.input(),
            new double[]{inner.argument(), constant},
            new boolean[]{inner.specificType() == DensityFunctions.MulOrAdd.Type.MUL, product});
    }

    private double transform(double value) {

        for (int i = 0; i < constants.length; i++) {
            if (multiply[i]) {
                value = value * constants[i];
            }
            else {
                value = value + constants[i];
            }
        }

        return value;
    }

    @Override
    public double compute(FunctionContext context) {

        return transform(input.compute(context));
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        input.fillArray(values, provider);
        for (int i = 0; i < values.length; i++) {
            values[i] = transform(values[i]);
        }
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        int last = constants.length - 1;
        DensityFunctions.MulOrAdd.Type type;
        if (multiply[last]) {
            type = DensityFunctions.MulOrAdd.Type.MUL;
        }
        else {
            type = DensityFunctions.MulOrAdd.Type.ADD;
        }

        // Recreate only for remapping so native bounds and visitor semantics stay intact.
        var source = new DensityFunctions.MulOrAdd(type, mappingChild, minimum, maximum, constants[last]);
        return adapt(source.mapChildren(visitor));
    }

    @Override
    public double minValue() {

        return minimum;
    }

    @Override
    public double maxValue() {

        return maximum;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        throw new UnsupportedOperationException("NoiseChunk runtime arithmetic is not serializable");
    }
}
