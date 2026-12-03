package com.whichonespink.rtg.surface.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

import com.whichonespink.rtg.surface.rule.IndexedSurfaceSequence;
import com.whichonespink.rtg.surface.condition.PositionalGradientCondition;

/**
 * Replaces a recognised native vertical gradient with PositionalGradientCondition during RTG surface builds.
 * The replacement reproduces the first positional xoroshiro draw without allocating a generator per test.
 *
 * <p>Both the condition implementation and random-factory class must match the expected vanilla types.
 * Other implementations, factories and calls outside the active scope keep their original condition.
 * The optimization plugin gates this hook and its accessors together.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$VerticalGradientConditionSource")
public abstract class SurfaceGradientPreparationMixin {

    @ModifyReturnValue(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)"
        + "Lnet/minecraft/world/level/levelgen/SurfaceRules$Condition;", at = @At("RETURN"))
    private SurfaceRules.Condition rtg$prepareGradient(SurfaceRules.Condition original) {

        if (!Boolean.TRUE.equals(IndexedSurfaceSequence.ACTIVE.get())
            || !original.getClass().getName().equals("net.minecraft.world.level.levelgen.SurfaceRules"
            + "$VerticalGradientConditionSource$1VerticalGradientCondition")
            || !(original instanceof SurfaceGradientAccessor gradient)
            || gradient.rtg$factory().getClass() != XoroshiroRandomSource.XoroshiroPositionalRandomFactory.class) {
            return original;
        }

        var factory = (SurfaceRandomFactoryAccessor) gradient.rtg$factory();
        return new PositionalGradientCondition((SurfaceContextAccessor) (Object) gradient.rtg$context(),
            gradient.rtg$lower(), gradient.rtg$upper(), factory.rtg$seedLo(), factory.rtg$seedHi());
    }
}
