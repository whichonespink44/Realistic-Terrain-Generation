package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.noise.OpenSimplex2S;

/**
 * Produces the horizontal river-network distance used by ValleyRiverDensity.
 *
 * <p>Seeded points divide the plane into cells, and their shared boundaries provide connected river
 * routes. OpenSimplex bends the sample coordinates before the nearest cell and boundary are found.
 * Point jitter is bounded so each lookup can use a fixed local neighbourhood without reading chunks.
 *
 * <p>Spacing controls the size of the cells in block coordinates. The result is a scaled boundary
 * distance rather than a height, with values clamped between zero and eight. Y doesn't affect it.
 * The codec stores spacing only, and the function must be bound to a world seed before sampling.
 */
public record CellularRiverDensity(double spacing, long seed,
                                   boolean seeded) implements DensityFunction.SimpleFunction {

    public static final MapCodec<CellularRiverDensity> MAP_CODEC = Codec.doubleRange(128, 8192)
        .fieldOf("spacing").xmap(s -> new CellularRiverDensity(s, 0, false), CellularRiverDensity::spacing);
    private static final KeyDispatchDataCodec<CellularRiverDensity> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("cellular_river"), MAP_CODEC);
    }

    public CellularRiverDensity seeded(long worldSeed) {

        return new CellularRiverDensity(spacing, mix(worldSeed ^ 0x5254475249564552L), true);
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

    @Override
    public double compute(FunctionContext context) {

        if (!seeded) {
            throw new IllegalStateException("River network must be seeded");
        }

        double ox = context.blockX() / spacing, oz = context.blockZ() / spacing;
        // Limit distortion to reduce isolated distance pockets away from the river channel.
        double x = ox + .06 * OpenSimplex2S.noise2(seed, ox * 2, oz * 2) + .006 * OpenSimplex2S.noise2(seed + 2, ox * 9,
            oz * 9);
        double z = oz + .06 * OpenSimplex2S.noise2(seed + 1, ox * 2, oz * 2) + .006 * OpenSimplex2S.noise2(seed + 3,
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

    @Override
    public double minValue() {

        return 0;
    }

    @Override
    public double maxValue() {

        return 8;
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return CODEC;
    }
}
