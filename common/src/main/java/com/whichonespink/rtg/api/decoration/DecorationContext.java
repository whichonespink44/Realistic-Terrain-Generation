package com.whichonespink.rtg.api.decoration;

import java.util.random.RandomGenerator;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Provides bounded world access for one custom decoration attempt.
 *
 * <p>Positions must stay in the origin's chunk, within 32 blocks vertically of the origin and inside
 * the world's height bounds. Reads see queued writes before the underlying world. Each attempt allows
 * at most 4096 block reads and 4096 write calls, and neither existing nor new block entities can be written.
 *
 * <p>The context belongs to the callback's thread and expires when the attempt ends. Don't retain the
 * context or its random source. Use contains before accessing positions that may fall outside its bounds.
 */
public interface DecorationContext {

    BlockPos origin();

    Identifier biome();

    RandomGenerator random();

    boolean contains(BlockPos position);

    BlockState block(BlockPos position);

    /**
     * Queue a write without block entities. This API doesn't add neighbour notifications or scheduled ticks.
     */
    void setBlock(BlockPos position, BlockState state);
}
