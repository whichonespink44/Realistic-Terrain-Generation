package com.whichonespink.rtg.generation.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

import java.util.Objects;

/**
 * Computes the smooth minimum or maximum of the two inputs.
 * Equivalent to `smax(input, -input, factor)` in {@link SmoothBinaryOperation}.
 */
public final class SmoothUnaryOperation implements DensityFunction.SimpleFunction {

    private final Type type;
    private final double factor;
    private final double halfFactor;
    private final double inverseFactor;
    private final double minimum;
    private final double maximum;
    DensityFunction input;

    public SmoothUnaryOperation(DensityFunction input, Type type, double factor) {

        this.input = input;
        this.type = type;
        this.factor = factor;
        this.halfFactor = 0.5 * factor;
        this.inverseFactor = 1.0 / factor;
        this.minimum = compute(input.minValue());
        this.maximum = compute(input.maxValue());
    }


    @Override
    public double compute(FunctionContext context) {

        return this.compute(input.compute(context));
    }

    public double compute(double t) {

        return compute(type, t, halfFactor, inverseFactor);
    }

    private static double compute(Type type, double t, double halfFactor, double inverseFactor) {

        return switch (type) {
            case SMOOTH_ABS -> {
                double value = Math.abs(t);
                if (value < halfFactor) {
                    value += Mth.square(halfFactor - value) * inverseFactor;
                }
                yield value;
            }
        };
    }

    public static double compute(Type type, double t, double factor) {

        return compute(type, t, 0.5 * factor, 1.0 / factor);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new SmoothUnaryOperation(visitor.apply(input), type, factor);
    }

    @Override
    public double minValue() {

        return minimum;
    }

    @Override
    public double maxValue() {

        return maximum;
    }

    public Type type() {

        return type;
    }

    public double factor() {

        return factor;
    }

    public DensityFunction input() {

        return input;
    }

    @Override
    public boolean equals(Object o) {

        if (o == null || getClass() != o.getClass()) return false;
        SmoothUnaryOperation that = (SmoothUnaryOperation) o;
        return Double.compare(factor, that.factor) == 0 && type == that.type && Objects.equals(input, that.input);
    }

    @Override
    public int hashCode() {

        return Objects.hash(type, factor, input);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return type.codec;
    }

    public enum Type {

        SMOOTH_ABS("smooth_abs");

        Type(String name) {
            this.name = name;
        }

        private final String name;
        private final MapCodec<SmoothUnaryOperation> mapCodec =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                DensityFunction.CODEC.fieldOf("input").forGetter(SmoothUnaryOperation::input),
                Codec.doubleRange(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY).fieldOf("factor").forGetter(SmoothUnaryOperation::factor)
            ).apply(instance, (input, factor) -> new SmoothUnaryOperation(input, this, factor)));
        private final KeyDispatchDataCodec<SmoothUnaryOperation> codec = KeyDispatchDataCodec.of(mapCodec);
    }

    public static void register() {

        for (Type type : Type.values()) {
            Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id(type.name), type.mapCodec);
        }
    }
}
