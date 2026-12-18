package com.whichonespink.rtg.surface.rule;

import java.util.List;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Evaluates prepared rules in order until one returns a block. Pairs and triples use direct calls.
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

    public static SurfaceRules.SurfaceRule prepare(List<SurfaceRules.SurfaceRule> rules) {

        if (rules.size() == 2) {
            return new Pair(rules.get(0), rules.get(1));
        }

        if (rules.size() == 3) {
            return new Triple(rules.get(0), rules.get(1), rules.get(2));
        }

        return new IndexedSurfaceSequence(List.copyOf(rules));
    }

    private record Pair(SurfaceRules.SurfaceRule first, SurfaceRules.SurfaceRule second)
        implements SurfaceRules.SurfaceRule {

        @Override
        public BlockState tryApply(int x, int y, int z) {

            BlockState result = first.tryApply(x, y, z);
            if (result != null) {
                return result;
            }

            return second.tryApply(x, y, z);
        }
    }

    private record Triple(SurfaceRules.SurfaceRule first, SurfaceRules.SurfaceRule second,
                          SurfaceRules.SurfaceRule third) implements SurfaceRules.SurfaceRule {

        @Override
        public BlockState tryApply(int x, int y, int z) {

            BlockState result = first.tryApply(x, y, z);
            if (result != null) {
                return result;
            }

            result = second.tryApply(x, y, z);
            if (result != null) {
                return result;
            }

            return third.tryApply(x, y, z);
        }
    }
}
