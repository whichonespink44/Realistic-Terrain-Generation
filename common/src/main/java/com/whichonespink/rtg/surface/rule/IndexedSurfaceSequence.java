package com.whichonespink.rtg.surface.rule;

import java.util.List;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Evaluates prepared surface rules by index, returning the first non-null block in their original order.
 * A sequence with no matching rule returns null so its caller can continue.
 *
 * <p>The preparation mixin supplies the rule list. ACTIVE marks the current thread's RTG surface-build scope
 * for the preparation hooks, and the scope mixin restores its previous value even if the build fails.
 */
public final class IndexedSurfaceSequence implements SurfaceRules.SurfaceRule {

    public static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private final List<SurfaceRules.SurfaceRule> rules;

    public IndexedSurfaceSequence(List<SurfaceRules.SurfaceRule> rules) {

        this.rules = rules;
    }

    @Override
    public BlockState tryApply(int x, int y, int z) {

        for (int i = 0; i < rules.size(); i++) {
            BlockState result = rules.get(i).tryApply(x, y, z);
            if (result != null) {
                return result;
            }
        }

        return null;
    }
}
