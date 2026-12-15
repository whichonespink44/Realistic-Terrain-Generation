package com.whichonespink.rtg.terrain.noise;

import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.settings.GenerationSettings.CliffHeights;

/**
 * Raises selected shorelines towards a ledge within the configured height range above sea level.
 * The original height graph occurs once and is sampled once. Deep water and terrain above the
 * ledge band bypass the geographic selector. A separate broad signal varies ledge height without
 * changing cliff eligibility. Higher inland terrain keeps its existing shape.
 */
public record CoastalCliffDensity(DensityFunction original, DensityFunction strength, DensityFunction variation,
                                  double seaLevel, double minimumHeight, double maximumHeight)
    implements DensityFunction {

    public CoastalCliffDensity(DensityFunction original, DensityFunction strength, DensityFunction variation,
                               double seaLevel) {

        this(original, strength, variation, seaLevel, CliffHeights.DEFAULT_MINIMUM, CliffHeights.DEFAULT_MAXIMUM);
    }

    public static final MapCodec<CoastalCliffDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(CoastalCliffDensity::fields);

    private static App<RecordCodecBuilder.Mu<CoastalCliffDensity>, CoastalCliffDensity> fields(
        RecordCodecBuilder.Instance<CoastalCliffDensity> instance) {

        return instance.group(DensityFunction.CODEC.fieldOf("height").forGetter(CoastalCliffDensity::original),
                DensityFunction.CODEC.fieldOf("strength").forGetter(CoastalCliffDensity::strength),
                DensityFunction.CODEC.optionalFieldOf("variation", DensityFunctions.constant(1))
                    .forGetter(CoastalCliffDensity::variation),
                Codec.DOUBLE.fieldOf("sea_level").forGetter(CoastalCliffDensity::seaLevel),
                Codec.doubleRange(0, 64).optionalFieldOf("minimum_height", CliffHeights.DEFAULT_MINIMUM)
                    .forGetter(CoastalCliffDensity::minimumHeight),
                Codec.doubleRange(0, 64).optionalFieldOf("maximum_height", CliffHeights.DEFAULT_MAXIMUM)
                    .forGetter(CoastalCliffDensity::maximumHeight))
            .apply(instance, CoastalCliffDensity::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("coastal_cliff"), MAP_CODEC);
    }

    public static double height(double original, double strength, double variation, double seaLevel) {

        return height(original, strength, variation, seaLevel, CliffHeights.DEFAULT_MINIMUM, CliffHeights.DEFAULT_MAXIMUM);
    }

    public static double height(double original, double strength, double variation, double seaLevel,
                                double minimumHeight, double maximumHeight) {

        if (original <= seaLevel - 1 || original >= seaLevel + maximumHeight || strength <= 0) {
            return original;
        }

        double weight = Math.clamp(strength, 0, 1);
        double target = seaLevel + ledgeHeight(variation, minimumHeight, maximumHeight);
        double face = Math.clamp((original - (seaLevel - 1)) / 4, 0, 1);
        face = face * face * (3 - 2 * face);
        return original + weight * face * Math.max(0, target - original);
    }

    public static double ledgeHeight(double variation) {

        return ledgeHeight(variation, CliffHeights.DEFAULT_MINIMUM, CliffHeights.DEFAULT_MAXIMUM);
    }

    public static double ledgeHeight(double variation, double minimumHeight, double maximumHeight) {

        double amount = Math.clamp((variation + .6) / 1.2, 0, 1);
        amount = amount * amount * (3 - 2 * amount);
        return minimumHeight + (maximumHeight - minimumHeight) * amount;
    }

    @Override
    public double compute(FunctionContext context) {

        double value = original.compute(context);
        if (value <= seaLevel - 1 || value >= seaLevel + maximumHeight) {
            return value;
        }

        double weight = strength.compute(context);
        if (weight <= 0) {
            return value;
        }

        return height(value, weight, variation.compute(context), seaLevel, minimumHeight, maximumHeight);
    }

    @Override
    public void fillArray(double[] values, ContextProvider context) {

        context.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new CoastalCliffDensity(visitor.apply(original), visitor.apply(strength), visitor.apply(variation), seaLevel, minimumHeight, maximumHeight);
    }

    @Override
    public double minValue() {

        return original.minValue();
    }

    @Override
    public double maxValue() {

        return Math.max(original.maxValue(), seaLevel + maximumHeight);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}
