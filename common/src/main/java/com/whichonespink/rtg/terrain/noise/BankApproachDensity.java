package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Calculates how strongly a river-bank approach should influence the surrounding terrain.
 *
 * <p>The distance input measures position across the river corridor and relief selects between narrow,
 * medium and broad shoulders. The result is a weight from zero to one, not a terrain height. Each child
 * function is sampled at most once, and positions beyond the widest shoulder don't sample relief.
 *
 * <p>The registered density type lets JSON graphs use this calculation without duplicating its input
 * graphs. Its spline calculations deliberately use float arithmetic to match the native splines.
 * Changing that precision or the operation order can move generated block boundaries.
 */
public record BankApproachDensity(DensityFunction distance, DensityFunction relief) implements DensityFunction {

    public static final MapCodec<BankApproachDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        DensityFunction.CODEC.fieldOf("distance").forGetter(BankApproachDensity::distance),
        DensityFunction.CODEC.fieldOf("relief").forGetter(BankApproachDensity::relief)).apply(i, BankApproachDensity::new));

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("bank_approach"), MAP_CODEC);
    }

    private static double smooth(double value, float low, float high) {

        float x = (float) value;
        if (x <= low) {
            return 0;
        }

        if (x >= high) {
            return 1;
        }

        float t = (x - low) / (high - low);
        return Mth.lerp(t, 0f, 1f) + t * (1f - t) * Mth.lerp(t, -1f, 1f);
    }

    public static double weight(double distance, double relief) {

        double remaining = 1 + -1 * Math.clamp((1 / (.40 - .03)) * (distance + -.03), 0, 1);
        double low = remaining * remaining;
        double middle = 1 + -1 * smooth(distance, .03f, 1.10f);
        double high = 1 + -1 * smooth(distance, .03f, 2.40f);
        double m = smooth(relief, 8f, 35f), h = smooth(relief, 40f, 120f);
        return (1 + -1 * h) * ((1 + -1 * m) * low + m * middle) + h * high;
    }

    @Override
    public double compute(FunctionContext context) {

        double d = distance.compute(context);

        // All three shoulders are exactly zero here, irrespective of terrain relief.
        // Match the widest native spline's float-coordinate cutoff.
        if ((float) d >= 2.40f) {
            return 0;
        }

        return weight(d, relief.compute(context));
    }

    @Override
    public void fillArray(double[] values, ContextProvider context) {

        context.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new BankApproachDensity(visitor.apply(distance), visitor.apply(relief));
    }

    @Override
    public double minValue() {

        return 0;
    }

    @Override
    public double maxValue() {

        return 1;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}

