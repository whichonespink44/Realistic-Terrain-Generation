package com.whichonespink.rtg.generation.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.whichonespink.rtg.Rtg;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.util.Objects;

/**
 * Computes the smooth minimum or maximum of the two inputs
 * Adapted from <a href="https://iquilezles.org/articles/smin/">...</a>
 */
public final class SmoothBinaryOperation implements DensityFunction.SimpleFunction {

    private final Type type;
    private final double factor;
    private final double quarterInverseFactor;
    private final double minimum;
    private final double maximum;
    DensityFunction left;
    DensityFunction right;

    public SmoothBinaryOperation(DensityFunction left, DensityFunction right, Type type, double factor) {

        this.left = left;
        this.right = right;
        this.type = type;
        this.factor = factor;
        this.quarterInverseFactor = 0.25 / factor;
        this.minimum = compute(left.minValue(), right.minValue());
        this.maximum = compute(left.maxValue(), right.maxValue());
    }


    @Override
    public double compute(FunctionContext context) {

        return this.compute(left.compute(context), right.compute(context));
    }

    public double compute(double a, double b) {

        return compute(type, a, b, factor, quarterInverseFactor);
    }

    private static double compute(Type type, double a, double b, double factor, double quarterInverseFactor) {

        double delta = Math.abs(b - a);
        return switch (type) {
            case SMOOTH_MIN -> {
                double value = Math.min(a, b);
                if (delta < factor) {
                    value -= Mth.square(factor - delta) * quarterInverseFactor;
                }
                yield value;
            }
            case SMOOTH_MAX -> {
                double value = Math.max(a, b);
                if (delta < factor) {
                    value += Mth.square(factor - delta) * quarterInverseFactor;
                }
                yield value;
            }
        };
    }

    public static double compute(Type type, double a, double b, double factor) {

        return compute(type, a, b, factor, 0.25 / factor);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new SmoothBinaryOperation(visitor.apply(left), visitor.apply(right), type, factor);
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

    public DensityFunction left() {

        return left;
    }

    public DensityFunction right() {

        return right;
    }

    @Override
    public boolean equals(Object o) {

        if (o == null || getClass() != o.getClass()) return false;
        SmoothBinaryOperation that = (SmoothBinaryOperation) o;
        return Double.compare(factor, that.factor) == 0 && type == that.type && Objects.equals(left, that.left) && Objects.equals(right, that.right);
    }

    @Override
    public int hashCode() {

        return Objects.hash(type, factor, left, right);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return type.codec;
    }

    public enum Type {

        SMOOTH_MIN("smooth_min"),
        SMOOTH_MAX("smooth_max");

        Type(String name) {
            this.name = name;
        }

        private final String name;
        private final MapCodec<SmoothBinaryOperation> mapCodec =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                DensityFunction.CODEC.fieldOf("left").forGetter(SmoothBinaryOperation::left),
                DensityFunction.CODEC.fieldOf("right").forGetter(SmoothBinaryOperation::right),
                Codec.doubleRange(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY).fieldOf("factor").forGetter(SmoothBinaryOperation::factor)
            ).apply(instance, (left, right, factor) -> new SmoothBinaryOperation(left, right, this, factor)));
        private final KeyDispatchDataCodec<SmoothBinaryOperation> codec = KeyDispatchDataCodec.of(mapCodec);
    }

    public static void register() {

        for (Type type : Type.values()) {
            Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id(type.name), type.mapCodec);
        }
    }
}
