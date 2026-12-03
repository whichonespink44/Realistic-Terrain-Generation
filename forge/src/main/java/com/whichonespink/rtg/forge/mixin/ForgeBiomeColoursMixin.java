package com.whichonespink.rtg.forge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;

import com.whichonespink.rtg.forge.ForgeBiomePalette;

/**
 * Makes RTG palette replacements visible through Forge's effective biome-effects getter.
 * Biomes without a palette replacement retain their modifier-provided effects.
 */
@Mixin(Biome.class)
public abstract class ForgeBiomeColoursMixin implements ForgeBiomePalette {

    @Unique
    private BiomeSpecialEffects rtg$palette;

    @Override
    public void rtg$paletteEffects(BiomeSpecialEffects effects) {

        rtg$palette = effects;
    }

    @Inject(method = "getModifiedSpecialEffects", at = @At("RETURN"), cancellable = true)
    private void rtg$effectivePalette(CallbackInfoReturnable<BiomeSpecialEffects> callback) {

        if (rtg$palette != null) {
            callback.setReturnValue(rtg$palette);
        }
    }
}
