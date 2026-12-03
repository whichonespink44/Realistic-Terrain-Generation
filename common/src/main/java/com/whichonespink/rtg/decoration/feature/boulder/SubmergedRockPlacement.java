package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;

/**
 * Plans supported slab shapes beneath the water surface.
 *
 * <p>The material must be a slab. The supplied size sets a square footprint capped at seven blocks,
 * while height is sampled from SubmergedRockSettings in half-block units. Every occupied column needs
 * bed support, and every planned block needs source water at its position and above.
 *
 * <p>Full columns use double slabs and exposed half blocks use waterlogged bottom slabs.
 * UnderwaterPlacement performs the final water and stored-biome checks before writing the plan.
 */
public final class SubmergedRockPlacement {

    public static boolean plan(WorldGenLevel world, BlockPos position, SubmergedRockSettings settings,
                               BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        if (!(state.getBlock() instanceof SlabBlock)) {
            return false;
        }

        int height = settings.minHeight() + random.nextInt(settings.maxHeight() - settings.minHeight() + 1);
        var shape = LayeredBoulderShape.create(Math.min(size, 7), Math.min(size, 7), height, random);
        for (int x = 0; x < shape.length; x++) {
            for (int z = 0; z < shape[0].length; z++) {
                if (shape[x][z] > 0) {
                    var neighborPosition = position.offset(x - shape.length / 2, 0, z - shape[0].length / 2);
                    if (!UnderwaterPlacement.support(world, neighborPosition)) {
                        return false;
                    }

                    for (int h = 0; h < shape[x][z]; h += 2) {
                        var at = neighborPosition.above(h / 2);
                        if (!UnderwaterPlacement.water(world, at) || !UnderwaterPlacement.water(world, at.above())) {
                            return false;
                        }

                        boolean full = h + 1 < shape[x][z];
                        plan.put(at, state.setValue(SlabBlock.TYPE,
                            full ? SlabType.DOUBLE : SlabType.BOTTOM).setValue(SlabBlock.WATERLOGGED, !full));
                    }
                }
            }
        }

        return true;
    }
}
