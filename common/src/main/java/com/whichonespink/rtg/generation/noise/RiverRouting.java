package com.whichonespink.rtg.generation.noise;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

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
 * is bound, and mapChildren preserves those fields while mapping the density children. C2ME's density
 * compiler replaces the live sampler function with a compiled wrapper, so callers recover this router
 * through {@link #find} instead of an exact type check.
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

    /**
     * Returns the seeded router carried by a climate function.
     *
     * <p>The function may be this router, a vanilla marker or cache around it, or C2ME's compiled
     * density function. The compiled function keeps the original router as its blending fallback.
     * The search is bounded and returns null when no router is present.
     */
    public static RiverRouting find(DensityFunction function) {

        for (int depth = 0; depth < 8 && function != null; depth++) {
            if (function instanceof RiverRouting routing) {
                return routing;
            }

            if (function instanceof DensityFunctions.MarkerOrMarked marked) {
                DensityFunction wrapped = marked.wrapped();
                if (wrapped == function) {
                    return null;
                }

                function = wrapped;
                continue;
            }

            DensityFunction fallback = CompiledDensity.unwrap(function);
            if (fallback == null || fallback == function) {
                return null;
            }

            function = fallback;
        }

        return null;
    }

    /**
     * Returns a router whose woodland fields were seeded with the world, or throws when the climate
     * function doesn't carry one.
     */
    public static RiverRouting requireSeeded(DensityFunction function, String message) {

        var routing = find(function);
        if (routing == null || routing.woodlands() == null) {
            throw new IllegalStateException(message);
        }

        return routing;
    }

    /**
     * Returns the density function C2ME compiled, or null when the function is not a compiled wrapper.
     */
    static DensityFunction compiledOriginal(DensityFunction function) {

        return CompiledDensity.unwrap(function);
    }

    /**
     * Reads the original density function retained by C2ME's compiled wrapper. Absent when that mod
     * isn't loaded.
     */
    private static final class CompiledDensity {

        private static final Class<?> TYPE;
        private static final MethodHandle FALLBACK;

        static {
            Class<?> type = null;
            MethodHandle fallback = null;
            try {
                type = Class.forName("com.ishland.c2me.opts.dfc.common.gen.jvm.AbstractCompiledDensityFunction");
                var method = type.getDeclaredMethod("getFallback");
                method.setAccessible(true);
                fallback = MethodHandles.lookup().unreflect(method);
            }
            catch (ClassNotFoundException exception) {
                type = null;
                fallback = null;
            }
            catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(
                    "C2ME's density compiler is present, but RTG cannot read its compiled functions", exception);
            }

            TYPE = type;
            FALLBACK = fallback;
        }

        private static DensityFunction unwrap(DensityFunction function) {

            if (TYPE == null || !TYPE.isInstance(function)) {
                return null;
            }

            try {
                return (DensityFunction) FALLBACK.invoke(function);
            }
            catch (Throwable exception) {
                throw new IllegalStateException("Cannot unwrap a C2ME compiled density function", exception);
            }
        }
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
