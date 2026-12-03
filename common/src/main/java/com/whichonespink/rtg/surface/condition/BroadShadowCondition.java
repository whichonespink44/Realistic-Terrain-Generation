package com.whichonespink.rtg.surface.condition;

import com.whichonespink.rtg.surface.SurfacePatchMask;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Selects rock-shading strokes from nominal terrain shape and a fixed northwestern light direction.
 * It changes material selection, not terrain density, height or the world's lighting.
 *
 * <p>The depth function supplies a broad gradient and a local height envelope without reading neighbouring
 * chunks. Each applied condition owns its column cache and patch mask. Strokes taper at their vertical ends,
 * and patch filling is limited to a shallow surface veneer so it doesn't extend down cave walls.
 */
public record BroadShadowCondition(double cutoff) implements SurfaceRules.ConditionSource {

    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> NOISE = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.NOISE, Rtg.id("mountain_shadow"));

    public static double patch(net.minecraft.world.level.levelgen.synth.NormalNoise noise, int x, int y, int z) {

        return noise.getValue(x * .4, 0, z * .4);
    }

    public static final MapCodec<BroadShadowCondition> CODEC = Codec.doubleRange(-1, 1)
        .fieldOf("cutoff").xmap(BroadShadowCondition::new, BroadShadowCondition::cutoff);

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Rtg.id("broad_shadow"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.ConditionSource> codec() {

        return CODEC;
    }

    // Fixed artistic light from northwest (-X,-Z), elevated 45 degrees.
    // Normal of height field h(x,z) is (-dh/dx,1,-dh/dz).
    public static double strength(double dx, double dz) {

        double slope = Math.hypot(dx, dz);
        double weight = Math.clamp((slope - .25) / .95, 0, 1);
        weight = weight * weight * (3 - 2 * weight);
        double light = (.5 * dx + .5 * dz + Math.sqrt(.5)) / Math.sqrt(1 + dx * dx + dz * dz);
        return weight * Math.clamp((.65 - light) / .85, 0, 1);
    }

    public static double[] gradient(DensityFunction depth, int x, int z) {

        // Eight samples smooth the normal across a 24-block neighbourhood without chunk reads.
        double dx = 0, dz = 0;
        for (int offset : new int[]{-6, 6}) {
            dx += 128 * (depth.compute(new DensityFunction.SinglePointContext(x + 12, 128, z + offset)) - depth.compute(new DensityFunction.SinglePointContext(x - 12, 128, z + offset))) / 48;
            dz += 128 * (depth.compute(new DensityFunction.SinglePointContext(x + offset, 128, z + 12)) - depth.compute(new DensityFunction.SinglePointContext(x + offset, 128, z - 12))) / 48;
        }

        return new double[]{dx, dz};
    }

    public static boolean matches(double strength, double noise, double cutoff) {

        return strength > 0 && strength + .20 * Math.clamp(noise, -1, 1) > .5 + .35 * (cutoff + .35);
    }

    public record Stroke(double strength, double edge, double bottom, double top) {

        public boolean test(int y, double cutoff) {

            if (y <= bottom || y >= top) {
                return false;
            }

            // Only the two ends taper. There is no height-varying noise to punch interior holes.
            double taper = Math.clamp(Math.min(y - bottom, top - y) / 12, 0, 1);
            return matches(strength * taper, edge, cutoff);
        }
    }

    public static Stroke stroke(DensityFunction depth, net.minecraft.world.level.levelgen.synth.NormalNoise noise, int x, int z) {

        var g = gradient(depth, x, z);
        double low = height(depth, x, z), high = low;

        // Approximate the local foot/crest from the continuous height field, not neighbour chunks.
        // This is an artistic local envelope, not a watershed or true summit search.
        for (int dx : new int[]{-96, 0, 96}) {
            for (int dz : new int[]{-96, 0, 96}) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                double h = height(depth, x + dx, z + dz);
                low = Math.min(low, h);
                high = Math.max(high, h);
            }
        }

        double edge = patch(noise, x, 0, z), relief = high - low;
        double inset = Math.max(5, relief * .10);
        double variation = Math.clamp(edge, -1, 1) * Math.min(6, relief * .04);
        return raised(new Stroke(strength(g[0], g[1]), edge, low + inset + variation, high - inset + variation), high - 5);
    }

    public static Stroke raised(Stroke original, double ceiling) {

        double length = Math.max(0, original.top() - original.bottom() - 15);
        double top = Math.min(ceiling, original.top() + 17.5);
        return new Stroke(original.strength(), original.edge(), top - length, top);
    }

    public static final class Mask {

        private record Column(Stroke stroke, int y) {

        }

        private final java.util.Map<Long, Column> columns = new java.util.HashMap<>();
        private final DensityFunction depth;
        private final net.minecraft.world.level.levelgen.synth.NormalNoise noise;
        private final double cutoff;
        private final SurfacePatchMask filled;

        public Mask(DensityFunction depth, net.minecraft.world.level.levelgen.synth.NormalNoise noise, double cutoff) {

            this.depth = depth;
            this.noise = noise;
            this.cutoff = cutoff;
            filled = new SurfacePatchMask((x, z) -> {
                var c = column(x, z);
                return c.stroke.test(c.y, cutoff);
            });
        }

        private Column column(int x, int z) {

            long key = ((long) x << 32) | (z & 0xffffffffL);
            var c = columns.get(key);
            if (c == null) {
                c = new Column(stroke(depth, noise, x, z), (int) Math.floor(height(depth, x, z)));
                if (columns.size() >= 8192) {
                    columns.clear();
                }

                columns.put(key, c);
            }

            return c;
        }

        public boolean test(int x, int y, int z) {

            var c = column(x, z);
            if (c.stroke.test(y, cutoff)) {
                return true;
            }

            // Fill the surface veneer only, never extend painting down a cave wall.
            return y <= c.y && y >= c.y - 6 && filled.test(x, z);
        }
    }

    private static double height(DensityFunction depth, int x, int z) {

        return 128 + 128 * depth.compute(new DensityFunction.SinglePointContext(x, 128, z));
    }

    @Override
    public SurfaceRules.Condition apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        var random = access.rtg$random();
        var noise = random.getOrCreateNoise(NOISE);
        var mask = new Mask(random.sampler().depth(), noise, cutoff);
        return new SurfaceRules.Condition() {
            public boolean test() {

                return mask.test(access.rtg$x(), access.rtg$y(), access.rtg$z());
            }
        };
    }
}
