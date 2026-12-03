package com.whichonespink.rtg.generation.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.stateproviders.SimpleStateProvider;

import com.whichonespink.rtg.compat.biomesoplenty.VolcanoPools;
import com.whichonespink.rtg.config.WorldGenerationPolicies;
import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.generation.protection.LakeExposure;

/**
 * Rejects targeted lake attempts before native excavation begins.
 * With suppression enabled in natural RTG generation, simple-state lava lakes are rejected above Y63
 * or when the full footprint fails the roof check.
 *
 * <p>Native volcano pools take a separate path that checks volcanic geography and bypasses the ordinary
 * lake policy. Fluid classification uses an independent random source for the simple provider.
 * Other providers and generation paths retain native behaviour.
 */
@Mixin(LakeFeature.class)
public abstract class LakeProtectionMixin {

    // Reject the entire lake before excavation. Height alone misses exposed pools at sea level.
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void rtg$lakes(FeaturePlaceContext<LakeFeature.Configuration> context,
                           CallbackInfoReturnable<Boolean> cir) {

        if (VolcanoPools.nativePool(context.level()) && GenerationProtection.natural(context.level(),
            context.chunkGenerator())) {
            if (!VolcanoPools.insideVolcano(context.level(), context.origin())) {
                cir.setReturnValue(false);
            }

            return;
        }

        if (GenerationProtection.natural(context.level(), context.chunkGenerator())
            && WorldGenerationPolicies.get(context.chunkGenerator()).exposure().suppressLavaLakes()
            && context.config().fluid() instanceof SimpleStateProvider
            && context.config().fluid().getState(context.level(), RandomSource.create(0),
            context.origin()).getFluidState().is(FluidTags.LAVA)) {
            if (context.origin().getY() > 63 || LakeExposure.exposedLake(context.origin(),
                (x, z) -> LakeExposure.lakeRoof(context.level(), context.origin(), x, z))) {
                cir.setReturnValue(false);
            }
        }
    }
}
