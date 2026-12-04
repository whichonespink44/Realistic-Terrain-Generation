package com.whichonespink.rtg.generation.noise;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Arrays;
import java.util.Objects;

/**
 * Caches exact horizontal density samples for one NoiseChunk's serial computations.
 *
 * <p>DensityGraphMapper installs this runtime wrapper in place of ExactHorizontalCache when preparing
 * chunk columns. Its 256 slots retain full X/Z keys, so queries outside the chunk can replace entries
 * without returning a neighbouring column's value.
 *
 * <p>The argument must depend only on X/Z within the chunk's fixed binding context. This mutable cache
 * isn't shared between workers and can't be serialized.
 */
public final class ChunkHorizontalCache implements DensityFunction {

    private static final int COLUMN_BITS = 4;
    private static final int COLUMN_MASK = (1 << COLUMN_BITS) - 1;
    private static final int CACHE_ENTRIES = 1 << (COLUMN_BITS * 2);
    private final DensityFunction argument;
    private long[] keys;
    private double[] values;

    public ChunkHorizontalCache(DensityFunction argument) {

        this.argument = argument;
    }

    @Override
    public double compute(FunctionContext context) {

        int x = context.blockX();
        int z = context.blockZ();
        int slot = ((x & COLUMN_MASK) << COLUMN_BITS) | (z & COLUMN_MASK);
        long key = ((long) x << 32) | (z & 0xffffffffL);
        if (values != null && !Double.isNaN(values[slot]) && keys[slot] == key) {
            return values[slot];
        }

        double value = argument.compute(context);
        if (values == null) {
            keys = new long[CACHE_ENTRIES];
            values = new double[CACHE_ENTRIES];
            Arrays.fill(values, Double.NaN);
        }

        keys[slot] = key;
        values[slot] = value;
        return value;
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        provider.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new ChunkHorizontalCache(visitor.apply(argument));
    }

    @Override
    public double minValue() {

        return argument.minValue();
    }

    @Override
    public double maxValue() {

        return argument.maxValue();
    }

    @Override
    public boolean equals(Object o) {

        if (o == null || getClass() != o.getClass()) return false;
        ChunkHorizontalCache that = (ChunkHorizontalCache) o;
        return Objects.equals(argument, that.argument);
    }

    @Override
    public int hashCode() {

        return Objects.hashCode(argument);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        throw new UnsupportedOperationException("NoiseChunk runtime cache is not serializable");
    }
}
