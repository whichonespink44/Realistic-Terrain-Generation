package com.whichonespink.rtg.terrain.sampling;

import java.lang.ref.WeakReference;
import java.util.Arrays;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * Reuses exact NormalNoise samples made while evaluating RTG's nominal terrain height.
 *
 * <p>compute activates a table on the current thread while it samples a density function at Y=128.
 * NativeNoiseReuseMixin consults that table from Minecraft's noise-holder calls. The previous active
 * table is restored when the query finishes, including when evaluation throws.
 *
 * <p>The bounded table survives between queries on its worker. Entries match the noise object by
 * identity and all three coordinates by their raw double bits. Changing the climate sampler clears the
 * table, and an epoch check prevents a nested query from inserting a result after that change.
 *
 * <p>The sampler is held weakly, while cached noise objects remain until replacement or rebinding.
 * The startup switch rtg.disableNativeNoiseReuse bypasses this query scope for comparison runs.
 */
public final class NativeNoiseCache {

    private static final boolean DISABLED = Boolean.getBoolean("rtg.disableNativeNoiseReuse");
    private static final int CACHE_ENTRIES = 8192;
    private static final int ENTRIES_PER_SET = 4;
    private static final ThreadLocal<Table> TABLES = ThreadLocal.withInitial(Table::new);
    private static final ThreadLocal<Table> ACTIVE = new ThreadLocal<>();

    private NativeNoiseCache() {

    }

    public static Table current() {

        return ACTIVE.get();
    }

    public static double compute(Climate.Sampler sampler, DensityFunction function, int x, int z) {

        if (DISABLED) {
            return function.compute(new DensityFunction.SinglePointContext(x, 128, z));
        }

        Table table = TABLES.get();
        table.bind(sampler);
        Table previous = ACTIVE.get();
        ACTIVE.set(table);
        try {
            return function.compute(new DensityFunction.SinglePointContext(x, 128, z));
        }
        finally {
            ACTIVE.set(previous);
        }
    }

    /**
     * Worker-local storage shared with the noise-holder mixin during an active query.
     *
     * <p>Four entries share each hash bucket and are replaced in rotation. find returns either a
     * hit slot or the complemented bucket base, which put expects on a miss. The epoch ties that
     * pending insertion to the sampler that owned the table when lookup began.
     */
    public static final class Table {

        private final NormalNoise[] owners = new NormalNoise[CACHE_ENTRIES];
        private final long[] xs = new long[CACHE_ENTRIES];
        private final long[] ys = new long[CACHE_ENTRIES];
        private final long[] zs = new long[CACHE_ENTRIES];
        private final double[] values = new double[CACHE_ENTRIES];
        private final byte[] next = new byte[CACHE_ENTRIES / ENTRIES_PER_SET];
        private WeakReference<Climate.Sampler> sampler = new WeakReference<>(null);
        private long epoch;

        private void bind(Climate.Sampler current) {

            if (sampler.get() != current) {
                Arrays.fill(owners, null);
                Arrays.fill(next, (byte) 0);
                sampler = new WeakReference<>(current);
                epoch++;
            }
        }

        public long epoch() {

            return epoch;
        }

        // A miss encodes the set base so insertion need not repeat the hash.
        public int find(NormalNoise owner, double x, double y, double z) {

            long xb = Double.doubleToRawLongBits(x);
            long yb = Double.doubleToRawLongBits(y);
            long zb = Double.doubleToRawLongBits(z);
            long hash = xb ^ Long.rotateLeft(yb, 21) ^ Long.rotateLeft(zb, 42) ^ System.identityHashCode(owner);
            hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
            hash = (hash ^ (hash >>> 33)) * 0xc4ceb9fe1a85ec53L;
            int base = ((int) (hash ^ (hash >>> 33)) & (CACHE_ENTRIES / ENTRIES_PER_SET - 1)) * ENTRIES_PER_SET;
            for (int i = base; i < base + ENTRIES_PER_SET; i++) {
                if (owners[i] == owner && xs[i] == xb && ys[i] == yb && zs[i] == zb) {
                    return i;
                }
            }

            return ~base;
        }

        public double value(int slot) {

            return values[slot];
        }

        public void put(int miss, long expectedEpoch, NormalNoise owner, double x, double y, double z, double value) {

            // Nested evaluation may have rebound the worker table to another sampler.
            if (epoch != expectedEpoch) {
                return;
            }

            int base = ~miss;
            int set = base / ENTRIES_PER_SET;
            int slot = base + next[set];
            next[set] = (byte) ((next[set] + 1) & (ENTRIES_PER_SET - 1));
            xs[slot] = Double.doubleToRawLongBits(x);
            ys[slot] = Double.doubleToRawLongBits(y);
            zs[slot] = Double.doubleToRawLongBits(z);
            values[slot] = value;
            owners[slot] = owner;
        }
    }
}
