package com.whichonespink.rtg.surface.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.surface.condition.ConstantSurfaceCondition;
import com.whichonespink.rtg.surface.rule.EmptySurfaceRule;
import com.whichonespink.rtg.surface.rule.IndexedSurfaceSequence;

/**
 * Folds prepared conditional rules whose conditions carry an explicit constant marker.
 * A false marker becomes EmptySurfaceRule and a true marker returns the existing follow-up rule.
 *
 * <p>It doesn't evaluate arbitrary conditions or prepare the follow-up again. Rules without the accessor,
 * conditions without a marker and calls outside the active RTG surface scope remain unchanged.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$TestRuleSource")
public abstract class SurfaceTestPreparationMixin {

    @ModifyReturnValue(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)"
        + "Lnet/minecraft/world/level/levelgen/SurfaceRules$SurfaceRule;", at = @At("RETURN"))
    private SurfaceRules.SurfaceRule rtg$foldTest(SurfaceRules.SurfaceRule original) {

        if (!Boolean.TRUE.equals(IndexedSurfaceSequence.ACTIVE.get())
            || !(original instanceof SurfaceTestAccessor test)) {
            return original;
        }

        if (test.rtg$condition() == ConstantSurfaceCondition.FALSE) {
            return EmptySurfaceRule.INSTANCE;
        }

        if (test.rtg$condition() == ConstantSurfaceCondition.TRUE) {
            return test.rtg$followup();
        }

        return original;
    }
}
