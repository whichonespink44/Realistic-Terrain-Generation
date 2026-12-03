package com.whichonespink.rtg.generation.noise;

import java.util.Arrays;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/**
 * Reuses temporary arrays when filling native addition densities.
 *
 * <p>The first input fills the destination before the second fills a leased scratch array. Addition
 * keeps the native operand order. Scratch arrays are cleared before reuse and returned in a finally
 * block, so partial fills and failures don't leak values into a later call.
 *
 * <p>A bounded thread-local pool retains only small idle arrays. Leased arrays aren't available to
 * nested calls, and the pool holds no density graphs. This runtime adapter has no codec.
 */
public final class ScratchAdditionDensity implements DensityFunction {

    private static final String NATIVE_CLASS = "net.minecraft.world.level.levelgen.DensityFunctions$Ap2";
    private static final int MAX_IDLE_BUFFERS = 8;
    private static final int MAX_RETAINED_BUFFER_LENGTH = 4096;
    private static final ThreadLocal<Buffers> LOCAL = ThreadLocal.withInitial(Buffers::new);
    private final double minimum;
    private final double maximum;
    private final DensityFunction first;
    private final DensityFunction second;

    private ScratchAdditionDensity(DensityFunction source, DensityFunctions.TwoArgumentSimpleFunction addition) {

        // Keep native cached bounds without retaining the original arithmetic node.
        minimum = source.minValue();
        maximum = source.maxValue();
        first = addition.argument1();
        second = addition.argument2();
    }

    public static DensityFunction adapt(DensityFunction source) {

        if (source.getClass().getName().equals(NATIVE_CLASS)) {
            var operation = (DensityFunctions.TwoArgumentSimpleFunction) source;
            if (operation.type() == DensityFunctions.TwoArgumentSimpleFunction.Type.ADD) {
                return new ScratchAdditionDensity(source, operation);
            }
        }

        return source;
    }

    @Override
    public double compute(FunctionContext context) {

        return first.compute(context) + second.compute(context);
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        first.fillArray(values, provider);
        Buffers buffers = LOCAL.get();
        double[] scratch = buffers.acquire(values.length);
        try {
            second.fillArray(scratch, provider);
            for (int i = 0; i < values.length; i++) {
                values[i] += scratch[i];
            }
        }
        finally {
            buffers.release(scratch);
        }
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        // Native addition visits left then right and rebuilds through the same factory.
        return adapt(DensityFunctions.add(visitor.apply(first), visitor.apply(second)));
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

        throw new UnsupportedOperationException("Runtime addition is not serializable");
    }

    private static final class Buffers {

        private final double[][] idle = new double[MAX_IDLE_BUFFERS][];
        private int count;

        double[] acquire(int length) {

            for (int i = 0; i < count; i++) {
                if (idle[i].length == length) {
                    double[] found = idle[i];
                    idle[i] = idle[--count];
                    idle[count] = null;

                    // Preserve fresh-array semantics for custom functions that only partially fill.
                    Arrays.fill(found, 0.0);
                    return found;
                }
            }

            return new double[length];
        }

        void release(double[] buffer) {

            if (count < idle.length && buffer.length <= MAX_RETAINED_BUFFER_LENGTH) {
                idle[count++] = buffer;
            }
        }
    }
}
