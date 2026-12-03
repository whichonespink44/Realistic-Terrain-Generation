package com.whichonespink.rtg.surface.condition;

import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Represents a surface condition whose answer is already fixed for the prepared rule context.
 *
 * <p>The preparation mixins recognise these shared enum values when removing false branches or unwrapping
 * true ones. They hold no mutable context and must only replace conditions known to be constant there.
 */
public enum ConstantSurfaceCondition implements SurfaceRules.Condition {

    TRUE, FALSE;

    @Override
    public boolean test() {

        return this == TRUE;
    }
}
