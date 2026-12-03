package com.whichonespink.rtg.workbench.forge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.forge.ForgeBiomePalette;
import com.whichonespink.rtg.forge.ForgeClimateAccess;

/**
 * Keeps Workbench's preview and cancellation in Forge's effective biome view.
 */
@Mixin(targets = "com.whichonespink.rtg.workbench.colour.LiveColourSession")
public abstract class ForgeLiveColoursMixin {

    @Redirect(method = {"flush", "cancel"}, at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$effects(Lnet/minecraft/world/level/biome/BiomeSpecialEffects;)V"))
    private void rtg$writeEffects(BiomeColoursAccessor access, BiomeSpecialEffects effects) {

        access.rtg$effects(effects);
        ((ForgeBiomePalette) access).rtg$paletteEffects(effects);
    }

    @Redirect(method = "nativeColour", at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$climate()Lnet/minecraft/world/level/biome/Biome$ClimateSettings;"))
    private Biome.ClimateSettings rtg$readClimate(BiomeColoursAccessor access) {

        return ForgeClimateAccess.read(access);
    }
}
