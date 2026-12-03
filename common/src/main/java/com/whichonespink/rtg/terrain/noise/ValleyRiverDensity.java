package com.whichonespink.rtg.terrain.noise;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Produces the channel and valley-shoulder signals used to shape RTG's rivers.
 *
 * <p>CellularRiverDensity supplies the shared route. Separate OpenSimplex fields vary channel width,
 * small edge detail and the broader valley width. The shoulder flag selects which signal this instance
 * returns. Both depend only on horizontal position, spacing and the bound world seed.
 *
 * <p>A bounded table on each worker stores both signals together. Graph copies can reuse an entry
 * when the exact coordinates, seed and spacing match. The table holds primitives only, so it doesn't
 * retain a world, registry or density graph. A colliding entry is simply replaced.
 *
 * <p>The codec stores spacing and the shoulder flag. Sampling requires a seeded instance. The blending
 * keeps the native spline's float arithmetic and operation order because changing them can alter terrain.
 */
public final class ValleyRiverDensity implements DensityFunction.SimpleFunction {

    public static final MapCodec<ValleyRiverDensity> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.doubleRange(128, 8192).fieldOf("spacing").forGetter(n -> n.spacing),
        Codec.BOOL.optionalFieldOf("shoulder", false).forGetter(n -> n.shoulder)
    ).apply(i, ValleyRiverDensity::new));
    private static final int SIZE = 1024;
    private static final ThreadLocal<Table> TABLES = ThreadLocal.withInitial(Table::new);

    /**
     * Worker-local channel and shoulder samples. Each slot stores the complete primitive key so
     * hash collisions can replace entries without returning another recipe's values.
     */
    private static final class Table {

        final long[] coords = new long[SIZE], seeds = new long[SIZE], spacings = new long[SIZE];
        final double[] channels = new double[SIZE], shoulders = new double[SIZE];
        final boolean[] valid = new boolean[SIZE];
    }

    private final double spacing;
    private final boolean shoulder, seeded;
    private final long seed;
    private final CellularRiverDensity network;
    private final OpenSimplexDensity width, detail, valley;

    public ValleyRiverDensity(double spacing, boolean shoulder) {

        this(spacing, shoulder, 0, false);
    }

    private ValleyRiverDensity(double spacing, boolean shoulder, long seed, boolean seeded) {

        this.spacing = spacing;
        this.shoulder = shoulder;
        this.seed = seed;
        this.seeded = seeded;
        network = new CellularRiverDensity(spacing, 0, false).seeded(seed);
        width = new OpenSimplexDensity(300, 2, 0x524956574944L, 0, .25).seeded(seed);
        detail = new OpenSimplexDensity(60, 2, 0x524956454447L, 0, .25).seeded(seed);
        valley = new OpenSimplexDensity(500, 2, 0x52495656414cL, 0, .25).seeded(seed);
    }

    public ValleyRiverDensity seeded(long seed) {

        return new ValleyRiverDensity(spacing, shoulder, seed, true);
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("valley_river"), MAP_CODEC);
    }

    // Preserve native two-point spline float arithmetic and the graph's operation order.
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
    public double compute(FunctionContext context) {

        if (!seeded) {
            throw new IllegalStateException("Valley rivers must be seeded");
        }

        long key = ((long) context.blockX() << 32) | (context.blockZ() & 0xffffffffL), bits = Double.doubleToLongBits(spacing);
        long hash = key;
        hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
        hash = (hash ^ (hash >>> 33)) * 0xc4ceb9fe1a85ec53L;
        int slot = (int) (hash ^ (hash >>> 33)) & (SIZE - 1);
        Table table = TABLES.get();
        if (!table.valid[slot] || table.coords[slot] != key || table.seeds[slot] != seed || table.spacings[slot] != bits) {
            double d = network.compute(context), w = smooth(width.compute(context)), v = smooth(valley.compute(context));
            table.channels[slot] = d * ((1 + -1 * w) * .65 + w * 1.35 + .20 * detail.compute(context));
            table.shoulders[slot] = d * ((1 + -1 * v) * .55 + v * 1.05);
            table.coords[slot] = key;
            table.seeds[slot] = seed;
            table.spacings[slot] = bits;
            table.valid[slot] = true;
        }

        return shoulder ? table.shoulders[slot] : table.channels[slot];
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

        return KeyDispatchDataCodec.of(MAP_CODEC);
    }
}
