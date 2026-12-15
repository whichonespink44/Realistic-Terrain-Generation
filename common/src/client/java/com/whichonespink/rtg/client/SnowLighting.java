package com.whichonespink.rtg.client;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps smooth light interpolation while removing partial snow's ambient darkening.
 */
public final class SnowLighting {

    public static boolean enabled;

    private SnowLighting() {

    }

    public static boolean applies(BlockState state) {

        return enabled && state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) < 8;
    }
}
