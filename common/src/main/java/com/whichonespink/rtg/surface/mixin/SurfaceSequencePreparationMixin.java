package com.whichonespink.rtg.surface.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.surface.rule.EmptySurfaceRule;
import com.whichonespink.rtg.surface.rule.IndexedSurfaceSequence;

/**
 * Simplifies prepared native surface sequences within the active RTG surface-build scope.
 * Known empty rules are removed without changing the order of the remaining rules.
 *
 * <p>An empty result becomes EmptySurfaceRule, a single result is returned directly, and multiple results
 * use direct calls or indexed traversal. Only random-access lists exposed by the accessor qualify.
 * Unrecognised sequences and calls outside the scope keep their original implementation.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$SequenceRuleSource")
public abstract class SurfaceSequencePreparationMixin {

    @ModifyReturnValue(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)"
        + "Lnet/minecraft/world/level/levelgen/SurfaceRules$SurfaceRule;", at = @At("RETURN"))
    private SurfaceRules.SurfaceRule rtg$prepareSequence(SurfaceRules.SurfaceRule original) {

        if (!Boolean.TRUE.equals(IndexedSurfaceSequence.ACTIVE.get())
            || !(original instanceof SurfaceSequenceAccessor sequence)) {
            return original;
        }

        List<SurfaceRules.SurfaceRule> rules = sequence.rtg$rules();

        // Keep unfamiliar list implementations on their original evaluation path.
        if (!(rules instanceof RandomAccess)) {
            return original;
        }

        List<SurfaceRules.SurfaceRule> retained = new ArrayList<>(rules.size());
        for (int i = 0; i < rules.size(); i++) {
            SurfaceRules.SurfaceRule rule = rules.get(i);
            if (rule != EmptySurfaceRule.INSTANCE) {
                retained.add(rule);
            }
        }

        if (retained.isEmpty()) {
            return EmptySurfaceRule.INSTANCE;
        }

        if (retained.size() == 1) {
            return retained.getFirst();
        }

        return IndexedSurfaceSequence.prepare(retained);
    }
}
