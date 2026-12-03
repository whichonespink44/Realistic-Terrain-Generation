package com.whichonespink.rtg.generation.noise;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.Function;

import com.sun.management.ThreadMXBean;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks temporary table rebinding and deferred release across recursive factory callbacks.
 */
public final class TemporaryWrapperTableTest {

    private static final String DISABLE = "rtg.disableTemporaryWrapperTableReuse";

    @GameTest
    public void reuse(GameTestHelper test) throws Exception {

        run();
        test.succeed();
    }

    public static void run() throws Exception {

        String saved = System.getProperty(DISABLE);
        String split = System.getProperty("rtg.disableTemporaryDensityWrappers");
        System.clearProperty(DISABLE);
        System.clearProperty("rtg.disableTemporaryDensityWrappers");
        try {
            storage();
            callbacks(false);
            callbacks(true);
            bounds();
            allocations();
        }
        finally {
            restore(DISABLE, saved);
            restore("rtg.disableTemporaryDensityWrappers", split);
        }
    }

    private static void storage() throws Exception {

        DensityWrapperCache first = new DensityWrapperCache();
        DensityFunction key = key(12);
        first.computeIfAbsent(key, TemporaryWrapperTableTest::identity);
        Object table = field(first, "temporary");
        Object persistent = field(first, "persistent");
        first.finishPreparation();
        cleared(table);
        WorkerProbe probe = new WorkerProbe();
        Thread worker = new Thread(probe);
        worker.start();
        worker.join();
        check(probe.failure == null && probe.table != table, "workers cannot borrow each other's tables");
        DensityWrapperCache second = new DensityWrapperCache();
        second.computeIfAbsent(key, TemporaryWrapperTableTest::identity);
        check(field(second, "temporary") == table, "cleared table reused");
        check(field(table, "owner") == second && field(table, "strategy") == field(second, "expressions"),
            "owner and hashing strategy rebound together");
        check(field(second, "persistent") != persistent, "persistent tables never pooled");
        first.beginPreparation();
        first.computeIfAbsent(key(13), TemporaryWrapperTableTest::identity);
        check(field(first, "temporary") != table, "live tables cannot be shared");
        second.finishPreparation();
        first.finishPreparation();
        check(field(first, "persistent") == persistent, "original persistent identity preserved");
        System.setProperty(DISABLE, "true");
        DensityWrapperCache fresh = new DensityWrapperCache();
        fresh.computeIfAbsent(key, TemporaryWrapperTableTest::identity);
        check(field(fresh, "temporary") != table, "diagnostic bypass ignores idle storage");
        Object discarded = field(fresh, "temporary");
        fresh.finishPreparation();
        cleared(discarded);
        System.clearProperty(DISABLE);
    }

    private static final class WorkerProbe implements Runnable {

        private Object table;
        private Throwable failure;

        @Override
        public void run() {

            try {
                DensityWrapperCache cache = new DensityWrapperCache();
                cache.computeIfAbsent(key(14), TemporaryWrapperTableTest::identity);
                table = field(cache, "temporary");
                cache.finishPreparation();
                cleared(table);
            }
            catch (Throwable exception) {
                failure = exception;
            }
        }
    }

    private static void callbacks(boolean fail) throws Exception {

        DensityWrapperCache cache = new DensityWrapperCache();
        DensityFunction key = key(21);
        FinishingFactory factory = new FinishingFactory(cache, fail);
        try {
            check(cache.computeIfAbsent(key, factory) == key, "callback result identity preserved");
            check(!fail && cache.get(key) == key, "finished callback promotes result to persistent cache");
        }
        catch (IllegalStateException exception) {
            check(fail && exception.getMessage().equals("fixture"), "factory failure propagated");
        }

        cleared(factory.original);
        factory.other.finishPreparation();
        cache.finishPreparation();
        cache.beginPreparation();
        check(cache.computeIfAbsent(key(22), TemporaryWrapperTableTest::identity) != null,
            "preparation recovers after callback completion or failure");
        cache.finishPreparation();
    }

    private static final class FinishingFactory implements Function<DensityFunction, DensityFunction> {

        private final DensityWrapperCache cache;
        private final boolean fail;
        private final DensityWrapperCache other = new DensityWrapperCache();
        private Object original;

        private FinishingFactory(DensityWrapperCache cache, boolean fail) {

            this.cache = cache;
            this.fail = fail;
        }

        @Override
        public DensityFunction apply(DensityFunction key) {

            try {
                original = field(cache, "temporary");
                cache.finishPreparation();
                other.computeIfAbsent(key(23), TemporaryWrapperTableTest::identity);
                check(field(other, "temporary") != original, "active callback table cannot be reborrowed");
                check(field(original, "owner") == cache, "callback retains original owner until unwind");
                cache.beginPreparation();
                cache.computeIfAbsent(key(24), TemporaryWrapperTableTest::identity);
                check(field(cache, "temporary") != original, "new preparation cannot reuse active old table");
            }
            catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }

            if (fail) {
                throw new IllegalStateException("fixture");
            }

            return key;
        }
    }

    private static void bounds() throws Exception {

        DensityWrapperCache seed = new DensityWrapperCache();
        seed.computeIfAbsent(key(1), TemporaryWrapperTableTest::identity);
        Object small = field(seed, "temporary");
        Field idle = small.getClass().getDeclaredField("IDLE");
        idle.setAccessible(true);
        ((ThreadLocal<?>) idle.get(null)).remove();
        DensityWrapperCache large = new DensityWrapperCache(16, 16, 200000);
        large.computeIfAbsent(key(2), TemporaryWrapperTableTest::identity);
        Object oversized = field(large, "temporary");
        large.finishPreparation();
        check(((ThreadLocal<?>) idle.get(null)).get() == null, "oversized initial capacity discarded");
        DensityWrapperCache grown = new DensityWrapperCache();
        for (int i = 0; i < 100000; i++) {
            grown.computeIfAbsent(key(i), TemporaryWrapperTableTest::identity);
        }

        Object expanded = field(grown, "temporary");
        grown.clear();
        grown.finishPreparation();
        check(((ThreadLocal<?>) idle.get(null)).get() == null, "grown capacity discarded even after clear");
        cleared(oversized);
        cleared(expanded);
        seed.finishPreparation();
    }

    private static void allocations() {

        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemorySupported()) {
            return;
        }

        bean.setThreadAllocatedMemoryEnabled(true);
        long fresh = allocated(bean, true);
        long pooled = allocated(bean, false);
        check(pooled < fresh, "controlled preparation allocation reduced");
        System.out.println("TEMPORARY TABLE ALLOCATION: fresh=" + fresh + " pooled=" + pooled);
    }

    private static long allocated(ThreadMXBean bean, boolean disabled) {

        System.setProperty(DISABLE, Boolean.toString(disabled));
        DensityFunction key = key(42);
        for (int i = 0; i < 4; i++) {
            prepare(key);
        }

        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 64; i++) {
            prepare(key);
        }

        return bean.getCurrentThreadAllocatedBytes() - before;
    }

    private static void prepare(DensityFunction key) {

        DensityWrapperCache cache = new DensityWrapperCache(16, 16, 65536);
        cache.computeIfAbsent(key, TemporaryWrapperTableTest::identity);
        cache.finishPreparation();
    }

    private static void cleared(Object table) throws Exception {

        check(((Map<?, ?>) table).isEmpty(), "returned table empty");
        for (String name : new String[]{"key", "value"}) {
            for (Object object : (Object[]) field(table, name)) {
                check(object == null, "all keys and values cleared");
            }
        }

        check(field(table, "owner") == null && field(table, "strategy") == null
            && field(table, "worker") == null, "idle table has no owner, strategy or thread references");
    }

    private static Object field(Object object, String name) throws ReflectiveOperationException {

        Class<?> type = object.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(object);
            }
            catch (NoSuchFieldException exception) {
                type = type.getSuperclass();
            }
        }

        throw new NoSuchFieldException(name);
    }

    private static DensityFunction key(int value) {

        return new DensityFunctions.HolderHolder(Holder.direct(DensityFunctions.constant(value)));
    }

    private static DensityFunction identity(DensityFunction function) {

        return function;
    }

    private static void restore(String property, String value) {

        if (value == null) {
            System.clearProperty(property);
        }
        else {
            System.setProperty(property, value);
        }
    }

    private static void check(boolean passed, String message) {

        if (!passed) {
            throw new AssertionError(message);
        }
    }
}
