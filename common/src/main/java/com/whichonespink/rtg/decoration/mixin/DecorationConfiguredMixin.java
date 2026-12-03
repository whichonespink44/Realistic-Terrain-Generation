package com.whichonespink.rtg.decoration.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;

import com.whichonespink.rtg.decoration.nativefeature.NativeFeaturePolicy;

/**
 * Applies the active biome recipe's policy before a configured feature places blocks.
 *
 * <p>NativeFeaturePolicy reads the placed-feature identity and stage from the surrounding decoration
 * context. Rejected calls return false before placement runs. Calls without an applicable context retain
 * the native path.
 */
@Mixin(ConfiguredFeature.class)
public class DecorationConfiguredMixin {

    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void rtg$filter(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {

        if (!NativeFeaturePolicy.allowed(level, pos)) {
            cir.setReturnValue(false);
        }
    }
}
