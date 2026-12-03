package com.whichonespink.rtg.terrain.noise;

import com.mojang.datafixers.kinds.App;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Limits mountain caverns and their connecting tunnels to the interior of solid terrain.
 *
 * <p>The terrain input supplies density before these caves are applied, depth supplies nominal cover,
 * and chambers supplies the combined cave shape. Positions below the upper cave range, close to the
 * terrain boundary or with too little cover keep their original terrain density. Farther inside the
 * mountain, the cave shape is admitted gradually using the weakest of the height, cover and density margins.
 *
 * <p>Depth is measured in 128-block units. It's an estimate from the density graph, not a measurement
 * of the nearest exposed block or a query of neighbouring terrain columns. The guard protects the
 * mountainside through those density inputs without searching generated chunks.
 *
 * <p>MountainCaves adds this function to the upper cave graph, and TerrainSettingsBuilder selects that
 * graph separately from the lower caves. It doesn't control carvers or fluid updates. The cover and
 * density checks run before the chamber input is sampled, so positions that fail them don't evaluate
 * the cave shape.
 */
public record ProtectedCaveDensity(DensityFunction terrain, DensityFunction depth, DensityFunction chambers)
    implements DensityFunction {

    public static final MapCodec<ProtectedCaveDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(
        ProtectedCaveDensity::fields);

    private static App<RecordCodecBuilder.Mu<ProtectedCaveDensity>, ProtectedCaveDensity> fields(
        RecordCodecBuilder.Instance<ProtectedCaveDensity> instance) {

        return instance.group(
            DensityFunction.CODEC.fieldOf("terrain").forGetter(ProtectedCaveDensity::terrain),
            DensityFunction.CODEC.fieldOf("depth").forGetter(ProtectedCaveDensity::depth),
            DensityFunction.CODEC.fieldOf("chambers").forGetter(ProtectedCaveDensity::chambers)
        ).apply(instance, ProtectedCaveDensity::new);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("protected_caves"), MAP_CODEC);
    }

    @Override
    public double compute(FunctionContext context) {

        double solid = terrain.compute(context);

        // Positive density keeps the guard away from the terrain boundary.
        if (context.blockY() <= 63 || solid <= 0.5) {
            return solid;
        }

        // Depth is nominal cover in 128-block units, not a neighbouring terrain-column query.
        double cover = depth.compute(context);
        if (cover <= 0.25) {
            return solid;
        }

        // The weakest margin controls the transition. Multiplying margins over-suppresses interiors.
        double strength = Math.min(ramp(cover, 0.25, 0.375), ramp(solid, 0.5, 1));
        strength = Math.min(strength, ramp(context.blockY(), 63, 79));

        // A bounded shell penalty can't let very dense mountains overwhelm native chamber shapes.
        double chamber = chambers.compute(context) + 2 * (1 - strength);
        return Math.min(solid, chamber);
    }

    private static double ramp(double value, double from, double to) {

        return Math.clamp((value - from) / (to - from), 0, 1);
    }

    @Override
    public void fillArray(double[] values, ContextProvider context) {

        context.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new ProtectedCaveDensity(visitor.apply(terrain), visitor.apply(depth), visitor.apply(chambers));
    }

    @Override
    public double minValue() {

        return Math.min(terrain.minValue(), chambers.minValue());
    }

    @Override
    public double maxValue() {

        return terrain.maxValue();
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}
