package com.whichonespink.rtg.generation.noise;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.Rtg;

/**
 * Caches exact samples of a horizontal density function within a fixed binding context.
 *
 * <p>Each wrapper has its own identity, while all wrappers on a thread share a bounded table of
 * coordinates, identities and values. The table doesn't retain density graphs. Mapping the argument
 * creates a fresh wrapper identity, preventing samples from an earlier binding from being reused.
 *
 * <p>Only X/Z-dependent expressions belong here. Blender inputs must remain bound to the same blender,
 * and Y-dependent, interpolated or structure-dependent functions aren't safe arguments. The registered
 * codec stores the argument, not cached samples.
 */
public final class ExactHorizontalCache implements DensityFunction {

    public static final MapCodec<ExactHorizontalCache> MAP_CODEC = DensityFunction.CODEC.fieldOf("argument")
        .xmap(ExactHorizontalCache::new, ExactHorizontalCache::argument);
    private static final KeyDispatchDataCodec<ExactHorizontalCache> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);
    private static final int CACHE_ENTRIES_BITS = 15;
    private static final int CACHE_ENTRIES = 1 << CACHE_ENTRIES_BITS;
    private static final int CACHE_ENTRIES_MASK = CACHE_ENTRIES - 1;
    private static final AtomicLong NEXT_ID = new AtomicLong();
    private static final ThreadLocal<Table> TABLES = ThreadLocal.withInitial(Table::new);
    private final long identity = NEXT_ID.incrementAndGet();
    private final DensityFunction argument;

    private static final class Table {

        final long[] keys = new long[CACHE_ENTRIES];
        final long[] owners = new long[CACHE_ENTRIES];
        final double[] values = new double[CACHE_ENTRIES];
    }

    public ExactHorizontalCache(DensityFunction argument) {

        this.argument = argument;
    }

    public DensityFunction argument() {

        return argument;
    }

    public static void register() {

        Registry.register(BuiltInRegistries.DENSITY_FUNCTION_TYPE, Rtg.id("exact_horizontal_cache"), MAP_CODEC);
    }

    @Override
    public double compute(FunctionContext context) {

        long key = ((long) context.blockX() << 32) | (context.blockZ() & 0xffffffffL);
        long hash = key ^ (identity * 0x9e3779b97f4a7c15L);
        hash = (hash ^ (hash >>> 33)) * 0xff51afd7ed558ccdL;
        hash = (hash ^ (hash >>> 33)) * 0xc4ceb9fe1a85ec53L;
        int slot = (int) (hash ^ (hash >>> (64 - CACHE_ENTRIES_BITS))) & CACHE_ENTRIES_MASK;
        Table table = TABLES.get();
        if (table.owners[slot] == identity && table.keys[slot] == key) {
            return table.values[slot];
        }

        double value = argument.compute(new SinglePointContext(context.blockX(), 0, context.blockZ()));
        table.keys[slot] = key;
        table.values[slot] = value;
        table.owners[slot] = identity;
        return value;
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {

        provider.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapChildren(Visitor visitor) {

        return new ExactHorizontalCache(visitor.apply(argument));
    }

    @Override
    public double minValue() {

        return argument.minValue();
    }

    @Override
    public double maxValue() {

        return argument.maxValue();
    }

    @Override
    public boolean equals(Object o) {

        if (o == null || getClass() != o.getClass()) return false;
        ExactHorizontalCache that = (ExactHorizontalCache) o;
        return Objects.equals(argument, that.argument);
    }

    @Override
    public int hashCode() {

        return Objects.hashCode(argument);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {

        return CODEC;
    }
}
