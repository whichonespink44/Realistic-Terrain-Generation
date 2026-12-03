package com.whichonespink.rtg.generation.noise;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Keeps repeated structure height queries within one synchronous structure-start operation.
 *
 * <p>StructureHeightScopeMixin opens the thread-local scope and restores any enclosing scope on close.
 * Results are separated by heightmap type and full X/Z coordinates. Changing the generator, random
 * state, height accessor or its bounds clears the stored heights.
 *
 * <p>The scope also owns a small StructureNoiseCache for prepared column samplers. Height entries are
 * bounded and cleared together when the limit is reached. Neither cache survives the enclosing scope
 * through a static reference.
 */
public final class StructureHeightCache implements AutoCloseable {

    public static final int ABSENT = Integer.MIN_VALUE;
    private static final int MAX_HEIGHT_ENTRIES = 2048;
    private static final ThreadLocal<StructureHeightCache> CURRENT = new ThreadLocal<>();
    private final StructureHeightCache previous;
    private final Long2IntOpenHashMap[] heights = new Long2IntOpenHashMap[Heightmap.Types.values().length];
    private NoiseBasedChunkGenerator generator;
    private RandomState random;
    private LevelHeightAccessor accessor;
    private int minY;
    private int height;
    private int entries;
    private StructureNoiseCache noise;

    private StructureHeightCache() {

        previous = CURRENT.get();
        CURRENT.set(this);
    }

    public static StructureHeightCache open() {

        return new StructureHeightCache();
    }

    public static StructureHeightCache current() {

        return CURRENT.get();
    }

    public void context(NoiseBasedChunkGenerator generator, RandomState random, LevelHeightAccessor accessor) {

        int minY = accessor.getMinY();
        int height = accessor.getHeight();
        if (this.generator != generator || this.random != random || this.accessor != accessor
            || this.minY != minY || this.height != height) {
            clearHeights();
            this.generator = generator;
            this.random = random;
            this.accessor = accessor;
            this.minY = minY;
            this.height = height;
        }
    }

    public StructureNoiseCache noise() {

        if (noise == null) {
            noise = new StructureNoiseCache();
        }

        return noise;
    }

    public int get(int x, int z, Heightmap.Types type) {

        Long2IntOpenHashMap values = heights[type.ordinal()];
        if (values == null) {
            return ABSENT;
        }

        return values.get(key(x, z));
    }

    public void put(int x, int z, Heightmap.Types type, int value) {

        if (entries >= MAX_HEIGHT_ENTRIES) {
            clearHeights();
        }

        Long2IntOpenHashMap values = heights[type.ordinal()];
        if (values == null) {
            values = new Long2IntOpenHashMap();
            values.defaultReturnValue(ABSENT);
            heights[type.ordinal()] = values;
        }

        long key = key(x, z);
        if (!values.containsKey(key)) {
            entries++;
        }

        values.put(key, value);
    }

    private static long key(int x, int z) {

        return (long) x << 32 | z & 0xffffffffL;
    }

    private void clearHeights() {

        for (Long2IntOpenHashMap values : heights) {
            if (values != null) {
                values.clear();
            }
        }

        entries = 0;
    }

    @Override
    public void close() {

        if (previous == null) {
            CURRENT.remove();
        }
        else {
            CURRENT.set(previous);
        }
    }
}
