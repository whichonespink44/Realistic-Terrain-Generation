package com.whichonespink.rtg.generation.noise;

import java.lang.reflect.Field;
import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.management.ThreadMXBean;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks exclusive scratch ownership, cleared graph references and bounded idle capacity.
 */
public final class DensityHashTableTest {

    private static final String DISABLE = "rtg.disableDensityHashTableReuse";

    @GameTest
    public void reuse(GameTestHelper test) throws Exception {

        String saved = System.getProperty(DISABLE);
        System.clearProperty(DISABLE);
        try {
            checkStorage();
            checkLifetimes();
            allocations();
        }
        finally {
            if (saved == null) {
                System.clearProperty(DISABLE);
            }
            else {
                System.setProperty(DISABLE, saved);
            }
        }

        test.succeed();
    }

    private static void checkStorage() throws Exception {

        DensityHashTable outer = DensityHashTable.acquire(16);
        DensityFunction key = DensityFunctions.constant(12);
        outer.put(key, 91);
        DensityHashTable inner = DensityHashTable.acquire(16);
        check(inner != outer && inner.isEmpty(), "nested preparations are exclusive");
        inner.release();
        outer.release();
        DensityHashTable reused = DensityHashTable.acquire(16);
        check(reused == inner, "only one idle table retained");
        check(outer.isEmpty(), "discarded table cleared");
        reused.put(key, 123);
        reused.release();
        Field keys = Reference2IntOpenHashMap.class.getDeclaredField("key");
        keys.setAccessible(true);
        for (Object retained : (Object[]) keys.get(reused)) {
            check(retained == null, "all graph references cleared");
        }

        Field owner = DensityHashTable.class.getDeclaredField("owner");
        owner.setAccessible(true);
        check(owner.get(reused) == null, "idle table drops worker ownership");
        AtomicReference<DensityHashTable> other = new AtomicReference<>();
        Thread worker = new Thread(new BorrowOnWorker(other));
        worker.start();
        worker.join();
        check(other.get() != reused, "workers do not share tables");
        check(DensityHashTable.acquire(16) == reused, "worker cannot consume caller's idle table");
        DensityHashTable large = DensityHashTable.acquire(200000);
        large.release();
        check(DensityHashTable.acquire(16) != large, "oversized backing storage discarded");
        DensityHashTable grown = DensityHashTable.acquire(16);
        for (int i = 0; i < 100000; i++) {
            grown.put(DensityFunctions.constant(i), i);
        }

        grown.clear();
        grown.release();
        check(DensityHashTable.acquire(16) != grown, "actual capacity remains bounded after clear");
        DensityHashTable abandoned = DensityHashTable.acquire(16);
        abandoned.put(key, 7);
        check(DensityHashTable.acquire(16) != abandoned, "unreleased preparation cannot enter pool");
        reused.release();
        System.setProperty(DISABLE, "true");
        DensityHashTable fresh = DensityHashTable.acquire(16);
        fresh.release();
        check(DensityHashTable.acquire(16) != fresh, "diagnostic bypass allocates fresh storage");
        System.clearProperty(DISABLE);
    }

    private static void checkLifetimes() throws Exception {

        DensityFunction expression = DensityFunctions.add(DensityFunctions.constant(2),
            DensityFunctions.cache2d(DensityFunctions.constant(3)));
        DensityExpressionHashes hashes = new DensityExpressionHashes(16);
        int expected = hashes.hashCode(expression);
        check(hashes.size() > 0, "preparation memoises expressions");
        hashes.release();
        hashes.release();
        check(hashes.size() == 0 && hashes.hashCode(expression) == expected, "late hashes unchanged");
        DensityExpressionHashes next = new DensityExpressionHashes(16);
        check(next.hashCode(expression) == expected, "reused storage yields identical hashes");
        next.release();
        hashes.beginPreparation();
        check(hashes.hashCode(expression) == expected, "later preparation reborrows safely");
        hashes.release();
        String saved = System.getProperty("rtg.disableDensityHashRelease");
        try {
            System.setProperty("rtg.disableDensityHashRelease", "true");
            DensityWrapperCache cache = new DensityWrapperCache();
            cache.put(expression, expression);
            int count = cache.hashEntries();
            cache.finishPreparation();
            check(count > 0 && cache.hashEntries() == count, "retain-hash diagnostic preserved");
            System.clearProperty("rtg.disableDensityHashRelease");
            cache.finishPreparation();
            check(cache.hashEntries() == 0 && cache.get(expression) == expression,
                "release preserves persistent lookup");
        }
        finally {
            if (saved == null) {
                System.clearProperty("rtg.disableDensityHashRelease");
            }
            else {
                System.setProperty("rtg.disableDensityHashRelease", saved);
            }
        }
    }

    private static void allocations() {

        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) {
            return;
        }

        bean.setThreadAllocatedMemoryEnabled(true);
        long fresh = allocated(bean, true);
        long pooled = allocated(bean, false);
        check(pooled < fresh, "bounded reuse reduces controlled scratch allocation");
        System.out.println("HASH TABLE ALLOCATION: fresh=" + fresh + " pooled=" + pooled);
    }

    private static long allocated(ThreadMXBean bean, boolean disabled) {

        System.setProperty(DISABLE, Boolean.toString(disabled));
        for (int i = 0; i < 4; i++) {
            DensityExpressionHashes hashes = new DensityExpressionHashes(65536);
            hashes.release();
        }

        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 64; i++) {
            DensityExpressionHashes hashes = new DensityExpressionHashes(65536);
            hashes.release();
        }

        return bean.getCurrentThreadAllocatedBytes() - before;
    }

    private record BorrowOnWorker(AtomicReference<DensityHashTable> result) implements Runnable {

        @Override
        public void run() {

            result.set(DensityHashTable.acquire(16));
            result.get().release();
        }
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
