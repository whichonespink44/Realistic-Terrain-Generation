package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Produces a horizontal dune shape with long windward rises and shorter lee faces.
 *
 * <p>A continuous repeating ridge pattern gives the dunes their direction. Seeded OpenSimplex bends
 * the ridges and adds broad variation and smaller detail. Scale controls their nominal spacing in blocks,
 * and extra octaves add detail without changing the main direction.
 *
 * <p>The sampled result is normalised between zero and one, not a block height. Terrain assembly
 * combines it with the dune base height and relief multiplier. JSON stores the shape settings without a
 * world seed, so the function must be seeded before it's evaluated.
 */
public record DuneDensity(double scale, int octaves, long seed,
                          boolean seeded) implements DensityFunction.SimpleFunction {

    public static final MapCodec<DuneDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.doubleRange(16, 4096).fieldOf("scale").forGetter(DuneDensity::scale),
        Codec.intRange(1, 6).optionalFieldOf("octaves", 3).forGetter(DuneDensity::octaves)).apply(i, DuneDensity::new));
    private static final KeyDispatchDataCodec<DuneDensity> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    public DuneDensity(double scale, int octaves) {

        this(scale, octaves, 0, false);
    }

    public DuneDensity seeded(long seed) {

        return new DuneDensity(scale, octaves, seed, true);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("dunes"), MAP_CODEC);
    }

    public static final double BASE_HEIGHT = 76;

    public static double heightMultiplier(double relief) {

        return relief * 1.5;
    }

    public static double rawHeight(double normalized, double relief) {

        return BASE_HEIGHT + heightMultiplier(relief) * normalized;
    }

    @Override
    public double compute(FunctionContext context) {

        if (!seeded) {
            throw new IllegalStateException("Dunes require a world seed");
        }

        double x = context.blockX(), z = context.blockZ();
        double bend = com.whichonespink.rtg.noise.OpenSimplex2S.noise2(seed ^ 0x44554e45L, x / (scale * 2), z / (scale * 2));
        double phase = (x * .83 + z * .55) / scale + bend * .65;

        // Smooth asymmetric waveform: long windward rise and shorter lee face, continuous at the wrap.
        double f = phase - Math.floor(phase), crest = f < .7 ? f / .7 : (1 - f) / .3;
        crest = crest * crest * (3 - 2 * crest);
        double broad = com.whichonespink.rtg.noise.OpenSimplex2S.noise2(seed ^ 0x44554e46L, x / (scale * 3), z / (scale * 3));
        double detail = 0, amplitude = .04;
        for (int i = 1; i < octaves; i++) {
            detail += amplitude * com.whichonespink.rtg.noise.OpenSimplex2S.noise2(seed + i, x / scale * (1 << i), z / scale * (1 << i));
            amplitude *= .3;
        }

        return Math.clamp(.12 + .76 * crest + .1 * broad + detail, 0, 1);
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

        return CODEC;
    }
}
