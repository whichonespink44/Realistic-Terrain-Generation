package com.whichonespink.rtg.generation.noise;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Reuses one cleared expression-hash table per worker between preparations.
 *
 * <p>Borrowing removes idle ownership immediately, so nested or abandoned preparations can't expose
 * live entries through the pool. The actual backing capacity limits idle storage to about 1 MiB
 * per worker with compressed references. Tables never retain a graph or worker while idle.
 */
final class DensityHashTable extends Reference2IntOpenHashMap<DensityFunction> {

    private static final int MAX_SLOTS = 131072;
    private static final ThreadLocal<DensityHashTable> IDLE = new ThreadLocal<>();
    private Thread owner;
    private boolean reusable;

    private DensityHashTable(int entries) {

        super(entries);
    }

    static DensityHashTable acquire(int entries) {

        boolean reuse = !Boolean.getBoolean("rtg.disableDensityHashTableReuse");
        DensityHashTable table = null;
        if (reuse) {
            table = IDLE.get();
            IDLE.remove();
        }

        if (table == null) {
            table = new DensityHashTable(entries);
        }

        table.owner = Thread.currentThread();
        table.reusable = reuse;
        return table;
    }

    void release() {

        boolean sameThread = owner == Thread.currentThread();
        owner = null;
        clear();
        if (sameThread && reusable && n <= MAX_SLOTS
            && !Boolean.getBoolean("rtg.disableDensityHashTableReuse") && IDLE.get() == null) {
            IDLE.set(this);
        }

        reusable = false;
    }
}
