package com.whichonespink.rtg.surface.condition;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.SurfaceTerrain;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Tests the local surface gradient as rise over run. A minimum of one corresponds to 45 degrees.
 */
public record LocalSlopeCondition(double minimum) implements SurfaceRules.ConditionSource {

    public LocalSlopeCondition() {

        this(1.0);
    }

    public static final MapCodec<LocalSlopeCondition> CODEC = com.mojang.serialization.Codec
        .doubleRange(0, 12).optionalFieldOf("minimum", 1.0)
        .xmap(LocalSlopeCondition::new, LocalSlopeCondition::minimum);

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Rtg.id("local_slope"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.ConditionSource> codec() {

        return CODEC;
    }

    // Array-only callers have no terrain sampler beyond the supplied chunk.
    public static double slope(int[] heights, int x, int z) {

        int x0 = Math.max(0, x - 3), x1 = Math.min(15, x + 3), z0 = Math.max(0, z - 3), z1 = Math.min(15, z + 3);
        double mx = (x0 + x1) * .5, mz = (z0 + z1) * .5, cx = 0, cz = 0, vx = 0, vz = 0;
        for (int zz = z0; zz <= z1; zz++) {
            for (int xx = x0; xx <= x1; xx++) {
                double dx = xx - mx, dz = zz - mz, h = heights[zz * 16 + xx];
                cx += dx * h;
                cz += dz * h;
                vx += dx * dx;
                vz += dz * dz;
            }
        }

        return Math.hypot(cx / vx, cz / vz);
    }

    @Override
    public SurfaceRules.Condition apply(SurfaceRules.Context context) {

        var access = (SurfaceContextAccessor) (Object) context;
        return new SurfaceRules.Condition() {

            private SurfaceTerrain.Local terrain;

            @Override
            public boolean test() {

                if (terrain == null) {
                    terrain = new SurfaceTerrain.Local(access.rtg$chunk(), Heightmap.Types.WORLD_SURFACE_WG,
                        access.rtg$random().sampler());
                }

                return terrain.slope(access.rtg$x(), access.rtg$z()) >= minimum;
            }
        };
    }
}
