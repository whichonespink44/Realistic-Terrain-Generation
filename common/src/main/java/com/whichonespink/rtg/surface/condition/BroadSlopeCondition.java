package com.whichonespink.rtg.surface.condition;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Tests broad terrain steepness using the sampler's continuous depth function.
 * The four height samples span sixteen blocks and don't require neighbouring chunk reads.
 *
 * <p>Each applied condition retains only its last horizontal result. This nominal slope is independent of
 * Y and differs from LocalSlopeCondition, which measures the generated chunk's heightmap.
 */
public record BroadSlopeCondition() implements SurfaceRules.ConditionSource {

    public static final MapCodec<BroadSlopeCondition> CODEC = MapCodec.unit(new BroadSlopeCondition());

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Rtg.id("broad_slope"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.ConditionSource> codec() {

        return CODEC;
    }

    public static double slope(DensityFunction depth, int x, int z) {

        double dx = 128 * (depth.compute(new DensityFunction.SinglePointContext(x + 8, 128, z)) - depth.compute(new DensityFunction.SinglePointContext(x - 8, 128, z))) / 16;
        double dz = 128 * (depth.compute(new DensityFunction.SinglePointContext(x, 128, z + 8)) - depth.compute(new DensityFunction.SinglePointContext(x, 128, z - 8))) / 16;
        return Math.hypot(dx, dz);
    }

    @Override
    public SurfaceRules.Condition apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        return new SurfaceRules.Condition() {
            private int lastX, lastZ;
            private boolean valid, result;

            public boolean test() {

                int x = access.rtg$x(), z = access.rtg$z();
                if (!valid || x != lastX || z != lastZ) {
                    result = slope(access.rtg$random().sampler().depth(), x, z) >= .65;
                    lastX = x;
                    lastZ = z;
                    valid = true;
                }

                return result;
            }
        };
    }
}
