package com.whichonespink.rtg.decoration.custom;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.random.RandomGenerator;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.api.decoration.DecorationContext;

/**
 * Buffers one custom decoration attempt within its chunk and vertical access bounds.
 *
 * <p>The callback reads its own pending writes before world state. Reads and write calls are limited
 * separately, block entities can't be written, and access is restricted to the creating thread while
 * the context is open. Closing discards the pending map.
 *
 * <p>CustomDecorationExecutor commits only accepted callbacks. Writes are applied in first-insertion
 * order with the latest queued state for each position. Commit isn't a rollback transaction, so a failed
 * world write can leave earlier writes in place.
 */
public final class CustomDecorationContext implements DecorationContext, AutoCloseable {

    private final WorldGenLevel level;
    private final BlockPos origin;
    private final Identifier biome;
    private final Random random;
    private final Thread owner = Thread.currentThread();
    private final Map<BlockPos, BlockState> writes = new LinkedHashMap<>();
    private boolean open = true;
    private int reads;
    private int writeCalls;

    public CustomDecorationContext(WorldGenLevel level, BlockPos origin, String biome, Random random) {

        this.level = level;
        this.origin = origin.immutable();
        this.biome = Identifier.parse(biome);
        this.random = random;
    }

    private void check() {

        if (!open || owner != Thread.currentThread()) {
            throw new IllegalStateException("Decoration context has expired or changed thread");
        }
    }

    @Override
    public BlockPos origin() {

        check();
        return origin;
    }

    @Override
    public Identifier biome() {

        check();
        return biome;
    }

    @Override
    public RandomGenerator random() {

        check();
        return random;
    }

    @Override
    public boolean contains(BlockPos pos) {

        check();
        return (pos.getX() >> 4) == (origin.getX() >> 4) && (pos.getZ() >> 4) == (origin.getZ() >> 4)
            && Math.abs((long) pos.getY() - origin.getY()) <= 32
            && pos.getY() >= level.getMinY() && pos.getY() < level.getMaxY()
            && level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private void requirePosition(BlockPos pos) {

        if (!contains(pos)) {
            throw new IllegalArgumentException("Decoration access outside current chunk/vertical bounds: " + pos);
        }
    }

    @Override
    public BlockState block(BlockPos pos) {

        requirePosition(pos);
        if (++reads > 4096) {
            throw new IllegalStateException("Decoration exceeded 4096 block reads");
        }

        var pending = writes.get(pos);
        return pending == null ? level.getBlockState(pos) : pending;
    }

    @Override
    public void setBlock(BlockPos pos, BlockState state) {

        requirePosition(pos);
        if (++writeCalls > 4096 || state.hasBlockEntity() || level.getBlockState(pos).hasBlockEntity()) {
            throw new IllegalArgumentException("Decoration write limit exceeded or block entity targeted");
        }

        writes.put(pos.immutable(), state);
    }

    public boolean commit() {

        check();
        boolean placed = false;
        for (var write : writes.entrySet()) {
            if (!level.setBlock(write.getKey(), write.getValue(), 2)) {
                throw new IllegalStateException("Worldgen rejected custom decoration write at " + write.getKey());
            }

            placed = true;
        }

        return placed;
    }

    @Override
    public void close() {

        open = false;
        writes.clear();
    }
}
