package com.whichonespink.rtg.surface.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.levelgen.SurfaceRules;

import com.whichonespink.rtg.surface.condition.ConstantSurfaceCondition;
import com.whichonespink.rtg.surface.rule.IndexedSurfaceSequence;

/**
 * Marks recognised constant biome conditions so prepared surface rules can discard impossible branches.
 * It runs only inside the active RTG surface-sequence scope.
 *
 * <p>The hidden-class, nest-host and generated-name checks restrict this conversion to lambdas from the
 * native biome condition source. The condition is evaluated once and replaced with a shared true or false
 * marker. Unrecognised conditions retain their original evaluation path.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource")
public abstract class SurfaceBiomeConditionMixin {

    @ModifyReturnValue(method = "apply(Lnet/minecraft/world/level/levelgen/SurfaceRules$Context;)"
        + "Lnet/minecraft/world/level/levelgen/SurfaceRules$Condition;", at = @At("RETURN"))
    private SurfaceRules.Condition rtg$markConstant(SurfaceRules.Condition original) {

        // Recognise only this native source's constant lambdas. Leave other conditions untouched.
        if (Boolean.TRUE.equals(IndexedSurfaceSequence.ACTIVE.get()) && original.getClass().isHidden()
            && original.getClass().getNestHost() == getClass().getNestHost()
            && original.getClass().getName().startsWith(getClass().getName() + "$$Lambda")) {
            return original.test() ? ConstantSurfaceCondition.TRUE : ConstantSurfaceCondition.FALSE;
        }

        return original;
    }
}
