package com.whichonespink.rtg.surface.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.levelgen.SurfaceRules;

@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$SequenceRuleSource")
public interface SurfaceSequenceSourceAccessor {

    @Accessor("sequence")
    List<SurfaceRules.RuleSource> rtg$sources();
}
