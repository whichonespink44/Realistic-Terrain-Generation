package com.whichonespink.rtg.neoforge.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.neoforge.NeoForgeBiomeClimate;

/**
 * Makes RTG's climate override visible to weather, native colours and network encoding.
 */
@Mixin(Biome.class)
public abstract class NeoForgeBiomeClimateMixin implements NeoForgeBiomeClimate {

    @Unique
    private Biome.ClimateSettings rtg$climateOverride;

    @Override
    public void rtg$climateOverride(Biome.ClimateSettings climate) {

        rtg$climateOverride = climate;
    }

    @Inject(method = "getModifiedClimateSettings", at = @At("RETURN"), cancellable = true)
    private void rtg$effectiveClimate(CallbackInfoReturnable<Biome.ClimateSettings> callback) {

        if (rtg$climateOverride != null) {
            callback.setReturnValue(rtg$climateOverride);
        }
    }
}
