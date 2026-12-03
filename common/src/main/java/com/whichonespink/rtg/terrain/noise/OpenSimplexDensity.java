package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Exposes horizontal fractal OpenSimplex2S noise as a Minecraft density function.
 *
 * <p>Scale controls the broad wavelength and octaves add finer detail. Optional domain warp bends the
 * sample coordinates, detail decay controls the smaller octaves, and hollow compression softens negative
 * values without moving positive hills. Y doesn't affect sampling and the result stays between -1 and 1.
 *
 * <p>JSON recipes store shape parameters and a salt, not the world seed. Seeding creates a new instance
 * using the world seed and that salt. OpenSimplexSeedMixin binds each RandomState independently before
 * sampling, and evaluating an unseeded function is an error.
 *
 * <p>The router binding method also seeds the related dune and river functions, including RiverRouting.
 * The original octave normalisation is retained when detail is reduced so the broad octave isn't
 * amplified as a side effect.
 */
public record OpenSimplexDensity(double scale, int octaves, long salt, double warp, double detailDecay,
                                 double hollowCompression, long seed, boolean seeded)
    implements DensityFunction.SimpleFunction {

    public static final MapCodec<OpenSimplexDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.doubleRange(16, 16384).fieldOf("scale").forGetter(OpenSimplexDensity::scale),
        Codec.intRange(1, 6).optionalFieldOf("octaves", 3).forGetter(OpenSimplexDensity::octaves),
        Codec.LONG.optionalFieldOf("salt", 0L).forGetter(OpenSimplexDensity::salt),
        Codec.doubleRange(0, 1).optionalFieldOf("warp", 0.0).forGetter(OpenSimplexDensity::warp),
        Codec.doubleRange(0, .5).optionalFieldOf("detail_decay", .5).forGetter(OpenSimplexDensity::detailDecay),
        Codec.doubleRange(0, 4).optionalFieldOf("hollow_compression", 0.0).forGetter(OpenSimplexDensity::hollowCompression)
    ).apply(i, OpenSimplexDensity::new));
    private static final KeyDispatchDataCodec<OpenSimplexDensity> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    public OpenSimplexDensity(double scale, int octaves, long salt) {

        this(scale, octaves, salt, 0, .5, 0, 0, false);
    }

    public OpenSimplexDensity(double scale, int octaves, long salt, double warp) {

        this(scale, octaves, salt, warp, .5, 0, 0, false);
    }

    public OpenSimplexDensity(double scale, int octaves, long salt, double warp, double detailDecay) {

        this(scale, octaves, salt, warp, detailDecay, 0, 0, false);
    }

    public OpenSimplexDensity(double scale, int octaves, long salt, double warp, double detailDecay, double hollowCompression) {

        this(scale, octaves, salt, warp, detailDecay, hollowCompression, 0, false);
    }

    public OpenSimplexDensity {

        if (!Double.isFinite(hollowCompression) || hollowCompression < 0 || hollowCompression > 4) {
            throw new IllegalArgumentException("Invalid hollow compression");
        }

        if (!Double.isFinite(detailDecay) || detailDecay < 0 || detailDecay > .5) {
            throw new IllegalArgumentException("Invalid detail decay");
        }

        if (!Double.isFinite(warp) || warp < 0 || warp > 1) {
            throw new IllegalArgumentException("Invalid domain warp");
        }

        if (!Double.isFinite(scale) || scale < 16 || scale > 16384 || octaves < 1 || octaves > 6) {
            throw new IllegalArgumentException("Invalid OpenSimplex2S parameters");
        }
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("opensimplex2s"), MAP_CODEC);
    }

    public OpenSimplexDensity seeded(long worldSeed) {

        return new OpenSimplexDensity(scale, octaves, salt, warp, detailDecay, hollowCompression, mix(worldSeed ^ salt), true);
    }

    public static NoiseRouter bind(NoiseRouter router, long worldSeed) {

        return router.mapAll(densityFunction -> seedFunction(densityFunction, worldSeed));
    }

    private static DensityFunction seedFunction(DensityFunction densityFunction, long worldSeed) {

        if (densityFunction instanceof OpenSimplexDensity n) {
            return n.seeded(worldSeed);
        }
        else if (densityFunction instanceof DuneDensity d) {
            return d.seeded(worldSeed);
        }
        else if (densityFunction instanceof CellularRiverDensity r) {
            return r.seeded(worldSeed);
        }
        else if (densityFunction instanceof ValleyRiverDensity v) {
            return v.seeded(worldSeed);
        }
        else if (densityFunction instanceof RiverPassageDensity passage) {
            return passage.seeded(worldSeed);
        }
        else if (densityFunction instanceof RiverRouting r) {
            return r.seeded(worldSeed);
        }
        else {
            return densityFunction;
        }
    }

    private static long mix(long n) {

        n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
        n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
        return n ^ (n >>> 31);
    }

    @Override
    public double compute(FunctionContext context) {

        if (!seeded) {
            throw new IllegalStateException("OpenSimplex2S must be bound to a RandomState seed before sampling");
        }

        double x = context.blockX(), z = context.blockZ();
        if (warp > 0) {

            // Evaluate both offsets at the original coordinates: continuous, seed-local and Y-independent.
            double wx = x / scale * 1.7, wz = z / scale * 1.7;
            x += scale * warp * OpenSimplex2S.noise2(mix(seed ^ 0x5741525058L), wx, wz);
            z += scale * warp * OpenSimplex2S.noise2(mix(seed ^ 0x574152505aL), wx, wz);
        }

        double sum = 0, weight = 1, normalizationWeight = 1, total = 0, frequency = 1 / scale;
        for (int i = 0; i < octaves; i++) {
            sum += weight * OpenSimplex2S.noise2(mix(seed + 0x9e3779b97f4a7c15L * i), x * frequency, z * frequency);

            // Keep the original denominator so attenuating detail never amplifies the broad octave.
            total += normalizationWeight;
            normalizationWeight *= .5;
            weight *= detailDecay;
            frequency *= 2;
        }

        // Explicit finite bounds for Minecraft's density optimizations, regardless of upstream normalization.
        return compressHollow(Math.clamp(sum / total, -1, 1), hollowCompression);
    }

    /**
     * Monotonic with matching first derivative at zero: no clipped floor or new extrema.
     */
    public static double compressHollow(double value, double strength) {

        return value < 0 && strength > 0 ? value / (1 - strength * value) : value;
    }

    @Override
    public double minValue() {

        return -1;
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
