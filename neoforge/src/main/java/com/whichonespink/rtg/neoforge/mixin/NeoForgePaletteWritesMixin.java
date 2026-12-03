package com.whichonespink.rtg.neoforge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.biome.colour.BiomeColours;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.neoforge.NeoForgeBiomePalette;

/**
 * Mirrors shared palette writes and native restoration into NeoForge's effective-effects view.
 * The original accessor still runs, and climate, generation and spawn settings remain untouched.
 */
@Mixin(BiomeColours.class)
public abstract class NeoForgePaletteWritesMixin {

    @Redirect(method = {"apply(Lnet/minecraft/world/level/biome/Biome;Ljava/lang/String;Lcom/whichonespink/rtg/biome/colour/ColourPalette;)V", "restore"},
        at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$effects(Lnet/minecraft/world/level/biome/BiomeSpecialEffects;)V"))
    private static void rtg$writeEffects(BiomeColoursAccessor access, BiomeSpecialEffects effects) {

        access.rtg$effects(effects);
        ((NeoForgeBiomePalette) access).rtg$paletteEffects(effects);
    }
}
