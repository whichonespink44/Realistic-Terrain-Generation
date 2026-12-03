package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Exposes the captured context, height bounds and random factory of vanilla's vertical gradient condition.
 * SurfaceGradientPreparationMixin uses them to construct an equivalent positional condition.
 *
 * <p>The target and synthetic field names belong to a specific native implementation. They need checking
 * when updating Minecraft, alongside the preparation hook's implementation and factory guards.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$VerticalGradientConditionSource$1VerticalGradientCondition")
public interface SurfaceGradientAccessor {

    @Accessor("val$ruleContext")
    SurfaceRules.Context rtg$context();

    @Accessor("val$trueAtAndBelow")
    int rtg$lower();

    @Accessor("val$falseAtAndAbove")
    int rtg$upper();

    @Accessor("val$randomFactory")
    PositionalRandomFactory rtg$factory();
}
