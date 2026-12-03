package com.whichonespink.rtg.terrain.sampling;

import java.util.Arrays;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Caches nominal terrain-height inputs for biome placement and surface queries on each worker.
 *
 * <p>Entries match the climate sampler, density-function identity and exact block X/Z coordinates.
 * Sampling happens at Y=128 through NativeNoiseCache. The height helper converts the sampled depth to
 * nominal height in blocks. It doesn't search for the highest solid block or inspect finished terrain.
 *
 * <p>The bounded table is reused between queries and holds its current sampler strongly. Rebinding to
 * a different sampler clears the entries. A nested query can rebind the same worker table, so a result
 * is stored only if the epoch still matches the query that produced it.
 *
 * <p>The startup switch rtg.disableTerrainQueryReuse bypasses this table. NativeNoiseCache still
 * controls reuse of the underlying noise samples independently.
 */
public final class TerrainQueryCache {

    private static final boolean DISABLED = Boolean.getBoolean("rtg.disableTerrainQueryReuse");
    private static final int SIZE = 8192;
    private static final int WAYS = 4;
    private static final ThreadLocal<Table> LOCAL = ThreadLocal.withInitial(Table::new);

    private TerrainQueryCache() {

    }

    /**
     * One worker's bounded sample store and sampler identity. The epoch changes on rebinding so
     * an in-flight query can't publish into a different sampler's table.
     */
    private static final class Table {

        final long[] keys = new long[SIZE];
        final DensityFunction[] functions = new DensityFunction[SIZE];
        final double[] values = new double[SIZE];
        final byte[] next = new byte[SIZE / WAYS];
        Climate.Sampler sampler;
        long epoch;

        void bind(Climate.Sampler current) {

            if (sampler != current) {
                Arrays.fill(functions, null);
                Arrays.fill(next, (byte) 0);
                sampler = current;
                epoch++;
            }
        }
    }

    static double sample(Climate.Sampler sampler, DensityFunction function, int x, int z) {

        if (DISABLED) {
            return NativeNoiseCache.compute(sampler, function, x, z);
        }

        Table table = LOCAL.get();
        table.bind(sampler);
        long epoch = table.epoch;
        long key = ((long) x << 32) | (z & 0xffffffffL);
        long hash = key ^ ((long) System.identityHashCode(function) * 0x9e3779b97f4a7c15L);
        hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
        int set = (int) (hash ^ (hash >>> 33)) & (SIZE / WAYS - 1);
        int base = set * WAYS;
        for (int i = base; i < base + WAYS; i++) {
            if (table.functions[i] == function && table.keys[i] == key) {
                return table.values[i];
            }
        }

        double value = NativeNoiseCache.compute(sampler, function, x, z);

        // A nested query may have switched worlds. Never publish into its context.
        if (table.epoch == epoch) {
            int slot = base + table.next[set];
            table.next[set] = (byte) ((table.next[set] + 1) & (WAYS - 1));
            table.keys[slot] = key;
            table.values[slot] = value;
            table.functions[slot] = function;
        }

        return value;
    }

    public static double height(Climate.Sampler sampler, int x, int z) {

        return 128 + 128 * sample(sampler, sampler.depth(), x, z);
    }
}
