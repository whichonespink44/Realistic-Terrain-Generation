package com.whichonespink.rtg.generation.noise;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenCustomHashMap;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

import com.whichonespink.rtg.terrain.noise.ValleyRiverDensity;

/**
 * Keeps canonical density wrappers while allowing preparation-only lookups to be released.
 *
 * <p>Known native arithmetic, spline, direct-holder and RTG river nodes can use a temporary table during preparation.
 * Direct holders can release lookups that return their existing child. Other mappings that create a different
 * wrapper, explicit puts and later lookups stay in the persistent table.
 * Finishing preparation drops temporary entries and normally releases expression-hash scratch storage.
 * Cleared temporary tables retain at most 131072 backing slots in one idle table per worker. Owner and
 * hashing-strategy references are detached before pooling. Active factory calls defer that release.
 *
 * <p>Nested preparation shares the outer scope. Diagnostic switches can retain the unsplit table or
 * hash scratch data. Both tiers use DensityExpressionHashes, and callback mutations are checked before
 * reusing a previously located insertion slot.
 */
public final class DensityWrapperCache extends AbstractMap<DensityFunction, DensityFunction> {

    private static final Class<?> ARITHMETIC = nativeDensityClass("Ap2");
    private static final Class<?> MAPPED = nativeDensityClass("Mapped");
    private final boolean split;
    private int temporaryEntries;
    private final DensityExpressionHashes expressions;
    private final WrapperTable persistent;
    private WrapperTable temporary;
    private boolean candidateStored;
    private boolean preparing = true;
    private final Set<Entry<DensityFunction, DensityFunction>> entries = new Entries();

    public DensityWrapperCache() {

        this(16, 16);
    }

    public DensityWrapperCache(int expectedEntries, int hashEntries) {

        this(expectedEntries, hashEntries, -1);
    }

    public DensityWrapperCache(int expectedPersistentEntries, int hashEntries, int expectedTemporaryEntries) {

        split = !Boolean.getBoolean("rtg.disableTemporaryDensityWrappers");
        expressions = new DensityExpressionHashes(hashEntries);
        int persistentEntries = expectedPersistentEntries;
        if (expectedTemporaryEntries < 0) {
            temporaryEntries = Math.max(16, expectedPersistentEntries / 2);
            if (split) {
                persistentEntries = temporaryEntries;
            }
        }
        else {
            temporaryEntries = Math.max(16, expectedTemporaryEntries);
            if (!split) {
                persistentEntries += expectedTemporaryEntries;
            }
        }

        persistent = new WrapperTable(persistentEntries, expressions, null);
    }

    public int persistentEntries() {

        return persistent.size();
    }

    private static Class<?> nativeDensityClass(String name) {

        try {
            return Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$" + name, false,
                DensityFunctions.class.getClassLoader());
        }
        catch (ClassNotFoundException | LinkageError exception) {

            // Unknown native implementations retain the persistent lookup path.
            return null;
        }
    }

    private static boolean candidate(DensityFunction function) {

        if (function == null) {
            return false;
        }

        Class<?> type = function.getClass();
        return type == ARITHMETIC || type == DensityFunctions.MulOrAdd.class
            || type == DensityFunctions.Spline.class || type == MAPPED
            || type == ValleyRiverDensity.class
            || function instanceof DensityFunctions.HolderHolder holder
            && holder.function() instanceof Holder.Direct<?>;
    }

    private static boolean temporaryResult(DensityFunction function, DensityFunction result) {

        if (result == function) {
            return true;
        }

        // Direct holders only unwrap an already prepared child. Keep replacement wrappers persistent.
        return function instanceof DensityFunctions.HolderHolder holder
            && holder.function() instanceof Holder.Direct<?> && holder.function().value() == result;
    }

    public int hashEntries() {

        return expressions.size();
    }

    public int temporaryEntries() {

        if (temporary == null) {
            return 0;
        }

        return temporary.size();
    }

    public boolean beginPreparation(int expectedTemporaryEntries, int expectedHashEntries) {

        // Nested preparation belongs to the outer scope, including its allocation hints.
        if (preparing) {
            return false;
        }

        temporaryEntries = Math.max(16, expectedTemporaryEntries);
        expressions.setExpectedEntries(Math.max(16, expectedHashEntries));
        return beginPreparation();
    }

    public boolean beginPreparation() {

        if (preparing) {
            return false;
        }

        preparing = true;
        expressions.beginPreparation();
        return true;
    }

    public void finishPreparation() {

        WrapperTable finished = temporary;
        temporary = null;
        preparing = false;
        if (finished != null) {
            finished.release();
        }

        if (!Boolean.getBoolean("rtg.disableDensityHashRelease")) {
            expressions.release();
        }
    }

    @Override
    public DensityFunction computeIfAbsent(DensityFunction function,
                                           Function<? super DensityFunction, ? extends DensityFunction> factory) {

        Objects.requireNonNull(factory);
        if (split && preparing && candidate(function)) {
            if (candidateStored) {
                DensityFunction found = persistent.get(function);
                if (found != null) {
                    return found;
                }

                // Preserve explicitly stored null entries and externally requested mappings.
                if (persistent.containsKey(function)) {
                    return persistent.computeIfAbsent(function, factory);
                }
            }

            if (temporary == null) {
                temporary = WrapperTable.acquire(temporaryEntries, expressions, this);
            }

            return temporary.computeIfAbsent(function, factory);
        }

        if (split && candidate(function)) {
            candidateStored = true;
        }

        return persistent.computeIfAbsent(function, factory);
    }

    @Override
    public DensityFunction get(Object key) {

        DensityFunction value = persistent.get(key);
        if (value != null || persistent.containsKey(key) || temporary == null) {
            return value;
        }

        return temporary.get(key);
    }

    @Override
    public boolean containsKey(Object key) {

        return persistent.containsKey(key) || temporary != null && temporary.containsKey(key);
    }

    @Override
    public int size() {

        int count = persistent.size();
        if (temporary != null) {
            count += temporary.size();
        }

        return count;
    }

    @Override
    public DensityFunction put(DensityFunction key, DensityFunction value) {

        DensityFunction previous = get(key);
        if (candidate(key)) {
            candidateStored = true;
            if (temporary != null) {
                temporary.remove(key);
            }
        }

        persistent.put(key, value);
        return previous;
    }

    @Override
    public DensityFunction remove(Object key) {

        DensityFunction previous = get(key);
        persistent.remove(key);
        if (temporary != null) {
            temporary.remove(key);
        }

        return previous;
    }

    @Override
    public void clear() {

        persistent.clear();
        if (temporary != null) {
            temporary.clear();
        }

        candidateStored = false;
    }

    @Override
    public Set<Entry<DensityFunction, DensityFunction>> entrySet() {

        return entries;
    }

    private final class Entries extends AbstractSet<Entry<DensityFunction, DensityFunction>> {

        @Override
        public int size() {

            return DensityWrapperCache.this.size();
        }

        @Override
        public void clear() {

            DensityWrapperCache.this.clear();
        }

        @Override
        public boolean contains(Object object) {

            if (!(object instanceof Map.Entry<?, ?> entry)) {
                return false;
            }

            return containsKey(entry.getKey()) && Objects.equals(get(entry.getKey()), entry.getValue());
        }

        @Override
        public boolean remove(Object object) {

            if (!contains(object)) {
                return false;
            }

            DensityWrapperCache.this.remove(((Map.Entry<?, ?>) object).getKey());
            return true;
        }

        @Override
        public Iterator<Entry<DensityFunction, DensityFunction>> iterator() {

            // Snapshot view keys so setValue can safely move entries between tiers.
            var keys = new ArrayList<DensityFunction>(size());
            keys.addAll(persistent.keySet());
            if (temporary != null) {
                keys.addAll(temporary.keySet());
            }

            return new EntryIterator(keys.iterator());
        }
    }

    private final class EntryIterator implements Iterator<Entry<DensityFunction, DensityFunction>> {

        private final Iterator<DensityFunction> keys;
        private DensityFunction current;
        private boolean removable;

        private EntryIterator(Iterator<DensityFunction> keys) {

            this.keys = keys;
        }

        @Override
        public boolean hasNext() {

            return keys.hasNext();
        }

        @Override
        public Entry<DensityFunction, DensityFunction> next() {

            current = keys.next();
            removable = true;
            return new ViewEntry(current);
        }

        @Override
        public void remove() {

            if (!removable) {
                throw new IllegalStateException();
            }

            DensityWrapperCache.this.remove(current);
            removable = false;
        }
    }

    private final class ViewEntry implements Entry<DensityFunction, DensityFunction> {

        private final DensityFunction key;

        private ViewEntry(DensityFunction key) {

            this.key = key;
        }

        @Override
        public DensityFunction getKey() {

            return key;
        }

        @Override
        public DensityFunction getValue() {

            return get(key);
        }

        @Override
        public DensityFunction setValue(DensityFunction value) {

            return put(key, value);
        }

        @Override
        public boolean equals(Object other) {

            return other instanceof Map.Entry<?, ?> entry && Objects.equals(key, entry.getKey())
                && Objects.equals(getValue(), entry.getValue());
        }

        @Override
        public int hashCode() {

            return Objects.hashCode(key) ^ Objects.hashCode(getValue());
        }
    }

    private static final class WrapperTable
        extends Object2ObjectOpenCustomHashMap<DensityFunction, DensityFunction> {

        private static final int MAX_IDLE_SLOTS = 131072;
        private static final ThreadLocal<WrapperTable> IDLE = new ThreadLocal<>();
        private DensityWrapperCache owner;
        private Thread worker;
        private boolean reusable;
        private boolean releaseRequested;
        private int activeCalls;
        private long mutationVersion;

        private WrapperTable(int expectedEntries, DensityExpressionHashes expressions, DensityWrapperCache owner) {

            super(expectedEntries, expressions);
            this.owner = owner;
        }

        private static WrapperTable acquire(int entries, DensityExpressionHashes expressions,
                                            DensityWrapperCache owner) {

            boolean reuse = !Boolean.getBoolean("rtg.disableTemporaryWrapperTableReuse");
            WrapperTable table = null;
            if (reuse) {
                table = IDLE.get();
                IDLE.remove();
            }

            if (table == null) {
                table = new WrapperTable(entries, expressions, owner);
            }

            table.owner = owner;
            table.strategy = expressions;
            table.worker = Thread.currentThread();
            table.reusable = reuse;
            table.releaseRequested = false;
            return table;
        }

        private void release() {

            // A factory can finish preparation while this table still has a live insertion call.
            releaseRequested = true;
            if (activeCalls != 0) {
                return;
            }

            boolean keep = reusable && worker == Thread.currentThread() && n <= MAX_IDLE_SLOTS
                && !Boolean.getBoolean("rtg.disableTemporaryWrapperTableReuse");
            clear();
            owner = null;
            strategy = null;
            worker = null;
            reusable = false;
            if (keep && IDLE.get() == null) {
                IDLE.set(this);
            }
        }

        @Override
        public DensityFunction put(DensityFunction key, DensityFunction value) {

            mutationVersion++;
            return super.put(key, value);
        }

        @Override
        public DensityFunction remove(Object key) {

            mutationVersion++;
            return super.remove(key);
        }

        @Override
        public void clear() {

            mutationVersion++;
            super.clear();
        }

        @Override
        public DensityFunction computeIfAbsent(DensityFunction function,
                                               Function<? super DensityFunction, ? extends DensityFunction> factory) {

            activeCalls++;
            try {
                return compute(function, factory);
            }
            finally {
                activeCalls--;
                if (releaseRequested && activeCalls == 0) {
                    release();
                }
            }
        }

        private DensityFunction compute(DensityFunction function,
                                        Function<? super DensityFunction, ? extends DensityFunction> factory) {

            Objects.requireNonNull(factory);

            // Reuse the located slot instead of hashing and probing again on insertion.
            Object[] keys = key;
            Object[] values = value;
            boolean nullKey = strategy.equals(function, null);
            int slot;
            boolean present;
            if (nullKey) {
                slot = n;
                present = containsNullKey;
            }
            else {
                slot = HashCommon.mix(strategy.hashCode(function)) & mask;
                while (keys[slot] != null && !strategy.equals(function, (DensityFunction) keys[slot])) {
                    slot = (slot + 1) & mask;
                }

                present = keys[slot] != null;
            }

            if (present && values[slot] != null) {
                return (DensityFunction) values[slot];
            }

            long previousVersion = mutationVersion;
            DensityFunction result = factory.apply(function);
            if (result == null) {
                return null;
            }

            if (owner != null && (!temporaryResult(function, result) || owner.temporary != this
                || owner.candidateStored && owner.persistent.containsKey(function))) {
                owner.put(function, result);
                return result;
            }

            // Callback edits can move probe slots even when the entry count is unchanged.
            if (key != keys || mutationVersion != previousVersion) {
                put(function, result);
                return result;
            }

            mutationVersion++;
            keys[slot] = function;
            values[slot] = result;
            if (!present) {
                if (nullKey) {
                    containsNullKey = true;
                }

                if (size++ >= maxFill) {
                    rehash(HashCommon.arraySize(size + 1, f));
                }
            }

            return result;
        }

    }

}
