package com.whichonespink.rtg.surface.condition;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.surface.mixin.SurfaceContextAccessor;

/**
 * Tests steepness by fitting a plane to generated heights within the current chunk.
 * The minimum is a rise-to-run ratio, so a value of one corresponds to a 45-degree slope.
 *
 * <p>The first test snapshots the world-surface heightmap and computes all column slopes. Later tests reuse
 * that snapshot. Neighbourhoods are clipped at chunk edges rather than reading adjacent chunks.
 * The shared slope calculation also accepts height arrays supplied by other surface rules.
 */
public record LocalSlopeCondition(double minimum) implements SurfaceRules.ConditionSource {

    public LocalSlopeCondition() {

        this(1.0);
    }

    public static final MapCodec<LocalSlopeCondition> CODEC = com.mojang.serialization.Codec.doubleRange(0, 12).optionalFieldOf("minimum", 1.0).xmap(LocalSlopeCondition::new, LocalSlopeCondition::minimum);

    public static void register() {

        Registry.register(BuiltInRegistries.MATERIAL_CONDITION, Rtg.id("local_slope"), CODEC);
    }

    @Override
    public MapCodec<? extends SurfaceRules.ConditionSource> codec() {

        return CODEC;
    }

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
            private double[] slopes;

            public boolean test() {

                if (slopes == null) {
                    int[] heights = new int[256];
                    var chunk = access.rtg$chunk();
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            heights[z * 16 + x] = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
                        }
                    }

                    slopes = new double[256];
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            slopes[z * 16 + x] = slope(heights, x, z);
                        }
                    }
                }

                // Rise/run 1 is 45 degrees. Independent of face orientation and mountain size.
                return slopes[(access.rtg$z() & 15) * 16 + (access.rtg$x() & 15)] >= minimum;
            }
        };
    }
}
