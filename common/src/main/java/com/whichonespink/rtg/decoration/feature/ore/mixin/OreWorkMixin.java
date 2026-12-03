package com.whichonespink.rtg.decoration.feature.ore.mixin;

import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.world.level.levelgen.feature.OreFeature;

/**
 * Triggers OreOptimizationPlugin's substitutions in native ore placement.
 * This mixin intentionally has no injected methods. The plugin uses its application to replace
 * recognised callback and iterator allocation sites with OreSectionAccess helpers.
 */
@Mixin(OreFeature.class)
public abstract class OreWorkMixin {

}
