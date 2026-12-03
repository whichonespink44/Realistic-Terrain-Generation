package com.whichonespink.rtg.surface.rule;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Represents a prepared surface rule that never selects a block.
 *
 * <p>Returning null allows later rules to run. The preparation mixins share this instance for impossible
 * branches and empty sequences, and recognise it when removing redundant sequence entries.
 */
public enum EmptySurfaceRule implements SurfaceRules.SurfaceRule {

    INSTANCE;

    @Override
    public BlockState tryApply(int x, int y, int z) {

        return null;
    }
}
