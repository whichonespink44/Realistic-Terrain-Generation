package com.whichonespink.rtg.generation.protection;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Tests whether non-solid space can be proven enclosed within a supplied bounding box.
 * Six-direction searches stop at solid-rendering blocks and treat escape from the bounds as exposure.
 *
 * <p>The search budget is cumulative across calls on this instance. Exceeding it also counts as exposure.
 * Only proven enclosed positions are cached. The block supplier must provide a stable view for that cache
 * to remain valid, and the caller controls which world positions it can read.
 */
public final class OutdoorExposure {

    private static final Direction[] SIDES = Direction.values();
    private static final int MAX_VISITED = 16384;
    private final BoundingBox bounds;
    private final Blocks blocks;
    private final LongOpenHashSet enclosed = new LongOpenHashSet();
    private int visitedCount;

    public OutdoorExposure(BoundingBox bounds, Blocks blocks) {

        this.bounds = bounds;
        this.blocks = blocks;
    }

    public boolean exposed(BlockPos origin) {

        if (enclosed.contains(origin.asLong()) || blocks.get(origin).isSolidRender()) {
            return false;
        }

        var seen = new LongOpenHashSet();
        var queue = new LongArrayFIFOQueue();
        seen.add(origin.asLong());
        queue.enqueue(origin.asLong());
        while (!queue.isEmpty()) {
            var pos = BlockPos.of(queue.dequeueLong());
            if (++visitedCount > MAX_VISITED || !bounds.isInside(pos)) {
                return true;
            }

            for (Direction direction : SIDES) {
                var next = pos.relative(direction);
                if (!seen.contains(next.asLong()) && !enclosed.contains(next.asLong())
                    && !blocks.get(next).isSolidRender()) {
                    seen.add(next.asLong());
                    queue.enqueue(next.asLong());
                }
            }
        }

        enclosed.addAll(seen);
        return false;
    }

    @FunctionalInterface
    public interface Blocks {

        BlockState get(BlockPos pos);
    }
}
