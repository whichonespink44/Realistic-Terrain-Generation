package com.whichonespink.rtg.surface.biome;

import java.util.Arrays;
import java.util.function.Supplier;

/**
 * Caches natural surface-biome IDs for one biome source, keyed by horizontal quart coordinates.
 * Quart coordinates identify four-block cells rather than individual blocks.
 *
 * <p>Each worker has a bounded local table and can reuse answers from a shared table on a local miss.
 * Sampler or settings identity changes invalidate the local answers and select a matching shared context.
 * Null answers aren't retained as cache hits. The rtg.disableSharedSurfaceBiomes switch disables only
 * sharing between workers.
 */
public final class SurfaceBiomeCache {

    private static final int SIZE = 4096;

    // Four ways reduce collisions without growing the bounded entry count.
    private static final int WAYS = 4;
    private static final int SETS = SIZE / WAYS;
    private static final boolean SHARED = !Boolean.getBoolean("rtg.disableSharedSurfaceBiomes");
    private final SharedSurfaceBiomes shared = new SharedSurfaceBiomes();
    private final ThreadLocal<Table> tables = ThreadLocal.withInitial(Table::new);

    private static final class Table {

        Object sampler;
        Object settings;
        final long[] keys = new long[SIZE];
        final String[] values = new String[SIZE];
        final byte[] next = new byte[SETS];
    }

    public String get(Object sampler, Object settings, int quartX, int quartZ, Supplier<String> lookup) {

        var table = tables.get();
        if (table.sampler != sampler || table.settings != settings) {
            Arrays.fill(table.values, null);
            table.sampler = sampler;
            table.settings = settings;
        }

        long key = ((long) quartX << 32) | (quartZ & 0xffffffffL);
        int hash = hash(key);
        int set = hash & (SETS - 1);
        int base = set * WAYS;
        int empty = -1;
        for (int way = 0; way < WAYS; way++) {
            int index = base + way;
            if (table.values[index] == null) {
                if (empty < 0) {
                    empty = index;
                }
            }
            else if (table.keys[index] == key) {
                return table.values[index];
            }
        }

        int slot;
        if (empty >= 0) {
            slot = empty;
        }
        else {

            // Retain several colliding coordinates without increasing the entry count.
            slot = base + table.next[set];
        }

        SharedSurfaceBiomes.Context context = null;
        String value = null;
        if (SHARED) {
            context = shared.context(sampler, settings);
            value = context.get(key, hash);
        }

        if (value == null) {

            // Never run placement while holding a shared-cache lock.
            value = lookup.get();
            if (context != null && value != null) {
                context.put(key, hash, value);
            }
        }

        table.keys[slot] = key;
        table.values[slot] = value;
        table.next[set] = (byte) ((slot - base + 1) % WAYS);
        return value;
    }

    private static int hash(long key) {

        long hash = (key ^ (key >>> 33)) * 0xff51afd7ed558ccdL;
        hash = (hash ^ (hash >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return (int) (hash ^ (hash >>> 33));
    }
}
