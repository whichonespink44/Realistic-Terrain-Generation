package com.whichonespink.rtg.neoforge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.neoforge.NeoForgeClimateAccess;

/**
 * Samples native swatches using the same effective climate as the rendered biome.
 */
@Mixin(targets = "com.whichonespink.rtg.config.ui.ColourSwatchResolver")
public abstract class NeoForgeColourSwatchClimateMixin {

    @Redirect(method = "sampleNative", at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$climate()Lnet/minecraft/world/level/biome/Biome$ClimateSettings;"))
    private Biome.ClimateSettings rtg$readClimate(BiomeColoursAccessor access) {

        return NeoForgeClimateAccess.read(access);
    }
}
