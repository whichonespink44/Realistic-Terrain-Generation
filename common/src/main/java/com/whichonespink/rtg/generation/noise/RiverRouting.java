package com.whichonespink.rtg.generation.noise;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import com.whichonespink.rtg.Rtg;

/**
 * Carries RTG's water and biome-selection fields alongside the climate weirdness function.
 *
 * <p>Normal density sampling and bounds still come from the original function. TerrainSignals and
 * placement queries read the separate river, lake and marsh functions, while SurfaceWaterAquifer uses
 * this wrapper to identify the authored water fields.
 *
 * <p>The codec stores the density functions. Woodland fields are runtime state seeded when the router
 * is bound, and mapChildren preserves those fields while mapping the density children.
 */
public record RiverRouting(DensityFunction original, DensityFunction river, DensityFunction lake, DensityFunction marsh,
                           WoodlandFields woodlands, DensityFunction passage,
                           DensityFunction passageWater) implements DensityFunction {

    public RiverRouting(DensityFunction original, DensityFunction river, DensityFunction lake) {

        this(original, river, lake, DensityFunctions.constant(0), null, DensityFunctions.constant(1), DensityFunctions.constant(1));
    }

    public RiverRouting(DensityFunction original, DensityFunction river, DensityFunction lake, DensityFunction marsh) {

        this(original, river, lake, marsh, null, DensityFunctions.constant(1), DensityFunctions.constant(1));
    }

    public RiverRouting(DensityFunction original, DensityFunction river, DensityFunction lake,
                        DensityFunction marsh, DensityFunction passage) {

        this(original, river, lake, marsh, null, passage, DensityFunctions.constant(1));
    }

    public RiverRouting(DensityFunction original, DensityFunction river, DensityFunction lake,
                        DensityFunction marsh, DensityFunction passage, DensityFunction passageWater) {

        this(original, river, lake, marsh, null, passage, passageWater);
    }

    public RiverRouting seeded(long seed) {

        return new RiverRouting(original, river, lake, marsh, WoodlandFields.seeded(seed), passage, passageWater);
    }

    public static final MapCodec<RiverRouting> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        DensityFunction.CODEC.fieldOf("original").forGetter(RiverRouting::original),
        DensityFunction.CODEC.fieldOf("river").forGetter(RiverRouting::river),
        DensityFunction.CODEC.optionalFieldOf("lake", DensityFunctions.constant(0)).forGetter(RiverRouting::lake),
        DensityFunction.CODEC.optionalFieldOf("marsh", DensityFunctions.constant(0)).forGetter(RiverRouting::marsh),
        DensityFunction.CODEC.optionalFieldOf("passage", DensityFunctions.constant(1)).forGetter(RiverRouting::passage),
        DensityFunction.CODEC.optionalFieldOf("passage_water", DensityFunctions.constant(1)).forGetter(RiverRouting::passageWater)).apply(i, RiverRouting::new));

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("river_routing"), MAP_CODEC);
    }

    @Override
    public double compute(FunctionContext context) {

        return original.compute(context);
    }

    @Override
    public void fillArray(double[] values, ContextProvider context) {

        context.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new RiverRouting(visitor.apply(original), visitor.apply(river), visitor.apply(lake), visitor.apply(marsh), woodlands, visitor.apply(passage), visitor.apply(passageWater));
    }

    @Override
    public double minValue() {

        return original.minValue();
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
