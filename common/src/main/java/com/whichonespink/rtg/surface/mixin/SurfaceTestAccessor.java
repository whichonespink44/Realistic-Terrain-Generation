package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Exposes the condition and follow-up rule of a prepared native conditional surface rule.
 * SurfaceTestPreparationMixin uses these references to fold only conditions already marked constant.
 *
 * <p>Neither reference is replaced through this accessor. The preparation hook returns the follow-up
 * directly for true conditions or a shared empty rule for false ones.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$TestRule")
public interface SurfaceTestAccessor {

    @Accessor("condition")
    SurfaceRules.Condition rtg$condition();

    @Accessor("followup")
    SurfaceRules.SurfaceRule rtg$followup();
}
