package com.whichonespink.rtg.surface.mixin;

import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.SurfaceRules;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Allows definition binding to install a compiled noise router and surface rule on generator settings.
 * TerraBlender integration also uses the surface-rule setter to attach its namespace dispatcher.
 *
 * <p>These writes belong to settings preparation and binding, not individual surface queries.
 * The accessors replace the fields directly, so callers must finish assembling the rule and router before
 * generation uses those settings.
 */
@Mixin(NoiseGeneratorSettings.class)
public interface SurfaceRuleSettingsAccessor {

    @Mutable
    @Accessor("noiseRouter")
    void rtg$noiseRouter(NoiseRouter router);

    @Mutable
    @Accessor("surfaceRule")
    void rtg$surfaceRule(SurfaceRules.RuleSource rule);
}
