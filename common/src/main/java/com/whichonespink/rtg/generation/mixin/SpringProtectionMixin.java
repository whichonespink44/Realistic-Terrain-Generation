package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SpringConfiguration;

import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.GenerationProtection;

/**
 * Suppresses configured water or lava spring attempts above Y63 during natural RTG generation.
 * Each fluid has its own config switch.
 *
 * <p>The height cutoff deliberately approximates exposure. It doesn't query terrain or inspect whether
 * the position opens onto a mountainside. Attempts at or below the cutoff retain native behaviour.
 */
@Mixin(SpringFeature.class)
public abstract class SpringProtectionMixin {

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void rtg$springs(FeaturePlaceContext<SpringConfiguration> context, CallbackInfoReturnable<Boolean> cir) {

        var policy = WorldGenerationPolicies.get(context.chunkGenerator()).exposure();

        // Deliberate height approximation: no extra terrain queries for every spring attempt.
        if (GenerationProtection.natural(context.level(), context.chunkGenerator()) && context.origin().getY() > 63
            && (context.config().state.is(FluidTags.WATER) && policy.suppressWaterSprings()
            || context.config().state.is(FluidTags.LAVA) && policy.suppressLavaSprings())) {
            cir.setReturnValue(false);
        }
    }
}
