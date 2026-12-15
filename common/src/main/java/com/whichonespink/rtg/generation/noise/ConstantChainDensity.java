package com.whichonespink.rtg.generation.noise;

import java.util.Objects;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Evaluates consecutive native constant additions and multiplications without recursive wrappers.
 *
 * <p>DensityGraphMapper builds this runtime adapter from MulOrAdd nodes. It folds the constants
 * into a scale and offset, so each sample needs one multiplication and one addition. Rounding
 * can differ from native evaluation, especially when terms cancel near zero.
 *
 * <p>The outer node's bounds and mapping child are retained so later visitors still see the native
 * mapping structure. This adapter isn't a serialized density type.
 */
public final class ConstantChainDensity implements DensityFunction {

    private final DensityFunction mappingChild;
    private final double minimum;
    private final double maximum;
    private final DensityFunction input;
    private final double mul;
    private final double add;
    private final double mappingConstant;
    private final DensityFunctions.MulOrAdd.Type mappingType;

    private ConstantChainDensity(DensityFunctions.MulOrAdd source, DensityFunction input,
                                 double mul, double add, double mappingConstant,
                                 DensityFunctions.MulOrAdd.Type mappingType) {

        // Preserve visitor identity without retaining the outer native arithmetic node.
        mappingChild = source.input();
        minimum = source.minValue();
        maximum = source.maxValue();
        this.input = input;
        this.mul = mul;
        this.add = add;
        this.mappingConstant = mappingConstant;
        this.mappingType = mappingType;
    }

    public static DensityFunction adapt(DensityFunction source) {

        Objects.requireNonNull(source);
        if (!(source instanceof DensityFunctions.MulOrAdd outer)) {
            return source;
        }

        double mul = 1.0;
        double add = 0.0;
        DensityFunction input;

        switch (outer.input()) {
            case null -> throw new NullPointerException();
            case ConstantChainDensity chain -> {
                mul = chain.mul;
                add = chain.add;
                input = chain.input;
            }
            case DensityFunctions.MulOrAdd inner -> {
                switch (inner.specificType()) {
                    case MUL -> mul = inner.argument();
                    case ADD -> add = inner.argument();
                }

                input = inner.input();
            }
            default -> {
                return source;
            }
        }

        double outerConstant = outer.argument();
        DensityFunctions.MulOrAdd.Type outerType = outer.specificType();

        switch (outerType) {
            case MUL -> {
                mul *= outerConstant;
                add *= outerConstant;
            }
            case ADD -> add += outerConstant;
        }

        return new ConstantChainDensity(outer, input, mul, add, outerConstant, outerType);
    }

    private double transform(double value) {

        return value * mul + add;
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

        // Recreate only for remapping so native bounds and visitor semantics stay intact.
        var source = new DensityFunctions.MulOrAdd(mappingType, mappingChild, minimum, maximum, mappingConstant);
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
    public boolean equals(Object other) {

        return other instanceof ConstantChainDensity chain
            && Double.compare(mappingConstant, chain.mappingConstant) == 0
            && Objects.equals(mappingChild, chain.mappingChild)
            && mappingType == chain.mappingType;
    }

    @Override
    public int hashCode() {

        // Match Objects.hash without boxing the constant or allocating a varargs array.
        int hash = 31 + Objects.hashCode(mappingChild);
        hash = 31 * hash + Double.hashCode(mappingConstant);
        return 31 * hash + Objects.hashCode(mappingType);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        throw new UnsupportedOperationException("NoiseChunk runtime arithmetic is not serializable");
    }
}
