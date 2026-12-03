package com.whichonespink.rtg.forge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.biome.BiomeClimateOverrides;
import com.whichonespink.rtg.biome.mixin.BiomeColoursAccessor;
import com.whichonespink.rtg.forge.ForgeClimateAccess;

/**
 * Keeps the shared override targets and lifecycle while using Forge's effective climate.
 */
@Mixin(BiomeClimateOverrides.class)
public abstract class ForgeClimateOverridesMixin {

    @Redirect(method = "apply", at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$climate()Lnet/minecraft/world/level/biome/Biome$ClimateSettings;"))
    private static Biome.ClimateSettings rtg$readClimate(BiomeColoursAccessor access) {

        return ForgeClimateAccess.read(access);
    }

    @Redirect(method = "apply", at = @At(value = "INVOKE", target = "Lcom/whichonespink/rtg/biome/mixin/BiomeColoursAccessor;rtg$climate(Lnet/minecraft/world/level/biome/Biome$ClimateSettings;)V"))
    private static void rtg$writeClimate(BiomeColoursAccessor access, Biome.ClimateSettings climate) {

        ForgeClimateAccess.write(access, climate);
    }

    @Inject(method = "apply", at = @At("RETURN"))
    private static void rtg$synchronizeClimate(HolderGetter<Biome> registry, CallbackInfo callback) {

        ForgeClimateAccess.synchronize(registry);
    }
}
