package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Lowers terrain along a river corridor with a continuous rise from the bed to the surrounding land.
 *
 * <p>The original and bed inputs are heights. Distance is the scaled river signal, converted here to a
 * cross-channel run, and influence controls how much of the lowering is applied. A smooth minimum joins
 * the bank to the original ground without introducing a separate shelf target.
 *
 * <p>Ground already at or below the bed is left alone. The influence is clamped before blending, so the
 * section doesn't raise the original ground or lower it below the bed. With no influence, compute skips
 * both the bed and distance samples. Each required input is evaluated once.
 */
public record RiverSectionDensity(DensityFunction original, DensityFunction bed,
                                  DensityFunction distance, DensityFunction influence) implements DensityFunction {

    public static final MapCodec<RiverSectionDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        DensityFunction.CODEC.fieldOf("original").forGetter(RiverSectionDensity::original),
        DensityFunction.CODEC.fieldOf("bed").forGetter(RiverSectionDensity::bed),
        DensityFunction.CODEC.fieldOf("distance").forGetter(RiverSectionDensity::distance),
        DensityFunction.CODEC.fieldOf("influence").forGetter(RiverSectionDensity::influence)).apply(i, RiverSectionDensity::new));

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("river_section"), MAP_CODEC);
    }

    public static double shape(double original, double bed, double distance, double influence) {

        if (influence <= 0 || original <= bed) {
            return original;
        }

        double run = Math.max(0, Math.abs(distance) * 200 - 6);

        // A rounded bed, a quicker underwater rise, then a sustained gentle land-side rise.
        double rounded = Math.sqrt(run * run + 4) - 2;
        double target = bed + .22 * rounded + 5 * (-Math.expm1(-rounded / 10));

        // Smooth minimum joins the original ground without a hard crease or raising wetlands.
        double blend = Math.max(0, 1 - Math.abs(original - target) / 4);
        double lowered = Math.min(original, target) - blend * blend;
        return original + (Math.max(bed, lowered) - original) * Math.clamp(influence, 0, 1);
    }

    @Override
    public double compute(FunctionContext context) {

        double h = original.compute(context), a = influence.compute(context);
        if (a <= 0) {
            return h;
        }

        return shape(h, bed.compute(context), distance.compute(context), a);
    }

    @Override
    public void fillArray(double[] values, ContextProvider context) {

        context.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new RiverSectionDensity(visitor.apply(original), visitor.apply(bed), visitor.apply(distance), visitor.apply(influence));
    }

    @Override
    public double minValue() {

        return Math.min(original.minValue(), bed.minValue());
    }

    @Override
    public double maxValue() {

        return original.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}
