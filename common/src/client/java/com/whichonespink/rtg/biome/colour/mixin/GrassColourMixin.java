package com.whichonespink.rtg.biome.colour.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.colour.BiomeColourClient;

/**
 * Applies RTG grass variation to Minecraft's resolved grass colour for a biome.
 *
 * <p>The return hook runs after the biome's own colour calculation and before spatial biome blending.
 * BiomeColourClient decides whether a current palette or preview applies and returns the original colour
 * when variation isn't active.
 */
@Mixin(Biome.class)
public abstract class GrassColourMixin {

    @Inject(method = "getGrassColor", at = @At("RETURN"), cancellable = true)
    private void rtg$grassVariation(double x, double z, CallbackInfoReturnable<Integer> cir) {

        cir.setReturnValue(BiomeColourClient.tint((Biome) (Object) this, x, z, cir.getReturnValue()));
    }
}
