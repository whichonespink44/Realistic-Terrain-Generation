package com.whichonespink.rtg.terrain;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.JsonOps;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.noise.OpenSimplex2S;
import com.whichonespink.rtg.terrain.noise.OpenSimplexDensity;
import com.whichonespink.rtg.terrain.noise.ValleyRiverDensity;

/**
 * Retains the original river inputs for historical placement fingerprints only.
 */
public final class RiverNetworkBaseline {

    private RiverNetworkBaseline() {

    }

    public static Climate.Sampler restore(Climate.Sampler sampler, long seed) {

        var visitor = new Restore(seed);
        return new Climate.Sampler(sampler.temperature().mapAll(visitor), sampler.humidity().mapAll(visitor),
            sampler.continentalness().mapAll(visitor), sampler.erosion().mapAll(visitor),
            sampler.depth().mapAll(visitor), sampler.weirdness().mapAll(visitor), List.of());
    }

    private static final class Restore implements DensityFunction.Visitor {

        private final long seed;
        private final Map<DensityFunction, DensityFunction> replacements = new IdentityHashMap<>();

        private Restore(long seed) {

            this.seed = seed;
        }

        @Override
        public DensityFunction apply(DensityFunction function) {

            if (!(function instanceof ValleyRiverDensity river)) {
                return function;
            }

            DensityFunction replacement = replacements.get(function);
            if (replacement == null) {
                var json = ValleyRiverDensity.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, river)
                    .getOrThrow().getAsJsonObject();
                boolean shoulder = json.has("shoulder") && json.get("shoulder").getAsBoolean();
                replacement = new HistoricalRiver(json.get("spacing").getAsDouble(), shoulder, seed);
                replacements.put(function, replacement);
            }

            return replacement;
        }
    }

    private static final class HistoricalRiver implements DensityFunction.SimpleFunction {

        private final double spacing;
        private final boolean shoulder;
        private final long seed;
        private final OpenSimplexDensity width;
        private final OpenSimplexDensity detail;
        private final OpenSimplexDensity valley;

        private HistoricalRiver(double spacing, boolean shoulder, long worldSeed) {

            this.spacing = spacing;
            this.shoulder = shoulder;
            seed = mix(worldSeed ^ 0x5254475249564552L);
            width = new OpenSimplexDensity(300, 2, 0x524956574944L, 0, .25).seeded(worldSeed);
            detail = new OpenSimplexDensity(60, 2, 0x524956454447L, 0, .25).seeded(worldSeed);
            valley = new OpenSimplexDensity(500, 2, 0x52495656414cL, 0, .25).seeded(worldSeed);
        }

        @Override
        public double compute(FunctionContext context) {

            double distance = network(context);
            if (shoulder) {
                double value = smooth(valley.compute(context));
                return distance * ((1 + -1 * value) * .55 + value * 1.05);
            }

            double value = smooth(width.compute(context));
            return distance * ((1 + -1 * value) * .65 + value * 1.35 + .20 * detail.compute(context));
        }

        private static double smooth(double value) {

            float x = (float) value, lo = -.7f, hi = .7f;
            if (x <= lo) {
                return 0;
            }

            if (x >= hi) {
                return 1;
            }

            float t = (x - lo) / (hi - lo);
            return Mth.lerp(t, 0f, 1f) + t * (1f - t) * Mth.lerp(t, -1f, 1f);
        }

        @Override
        public double minValue() {

            return 0;
        }

        @Override
        public double maxValue() {

            return shoulder ? 8.4 : 12.4;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Historical river samples are not serializable");
        }

        private static long mix(long n) {

            n = (n ^ (n >>> 30)) * 0xbf58476d1ce4e5b9L;
            n = (n ^ (n >>> 27)) * 0x94d049bb133111ebL;
            return n ^ (n >>> 31);
        }

        private double jitter(int x, int z, long salt) {

            return ((mix(
                seed ^ (x * 0x9e3779b97f4a7c15L) ^ (z * 0xc2b2ae3d27d4eb4fL) ^ salt) >>> 11) * 0x1.0p-53 - .5) * .7;
        }

        private double network(FunctionContext context) {

            double ox = context.blockX() / spacing, oz = context.blockZ() / spacing;
            double x = ox + .14 * OpenSimplex2S.noise2(seed, ox * 2, oz * 2) + .025 * OpenSimplex2S.noise2(seed + 2,
                ox * 9, oz * 9);
            double z = oz + .14 * OpenSimplex2S.noise2(seed + 1, ox * 2, oz * 2) + .025 * OpenSimplex2S.noise2(seed + 3,
                ox * 9, oz * 9);
            int cx = (int) Math.floor(x), cz = (int) Math.floor(z), nx = 0, nz = 0;
            double nearest = Double.POSITIVE_INFINITY, ax = 0, az = 0;
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    int ix = cx + dx, iz = cz + dz;
                    double px = ix + .5 + jitter(ix, iz, 0), pz = iz + .5 + jitter(ix, iz, 1);
                    double d = (px - x) * (px - x) + (pz - z) * (pz - z);
                    if (d < nearest) {
                        nearest = d;
                        ax = px;
                        az = pz;
                        nx = ix;
                        nz = iz;
                    }
                }
            }

            double edge = Double.POSITIVE_INFINITY;
            for (int dz = -2; dz <= 2; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    int ix = cx + dx, iz = cz + dz;
                    if (ix == nx && iz == nz) {
                        continue;
                    }

                    double bx = ix + .5 + jitter(ix, iz, 0), bz = iz + .5 + jitter(ix, iz, 1);
                    double vx = bx - ax, vz = bz - az;
                    double distance = ((bx - x) * (bx - x) + (bz - z) * (bz - z) - nearest) / (2 * Math.sqrt(
                        vx * vx + vz * vz));
                    edge = Math.min(edge, distance);
                }
            }

            // Existing masks interpret .03/.13 as channel core/edge: about 6/26 blocks.
            return Math.clamp(edge * spacing / 200, 0, 8);
        }

    }
}
