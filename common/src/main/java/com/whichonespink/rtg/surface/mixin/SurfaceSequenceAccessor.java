package com.whichonespink.rtg.surface.mixin;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Exposes the prepared rule list inside vanilla's surface sequence.
 * SurfaceSequencePreparationMixin reads it to remove known empty rules and preserve first-match order.
 *
 * <p>The accessor returns the underlying list. Preparation builds a separate retained list rather than
 * modifying it, and leaves list implementations without random access on the original path.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$SequenceRule")
public interface SurfaceSequenceAccessor {

    @Accessor("rules")
    List<SurfaceRules.SurfaceRule> rtg$rules();
}
