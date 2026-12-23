package com.whichonespink.rtg.surface.mixin;

import com.whichonespink.rtg.generation.GenerationIdentity;

import com.whichonespink.rtg.surface.biome.ScrollCachedBlendedJitteredBiomeSampler;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;

import com.whichonespink.rtg.surface.biome.SurfaceBiomeLookup;

/**
 * Shortcuts BiomeManager lookups during an active surface lookup scope when every candidate agrees.
 * SurfaceBiomeLookup checks the eight candidate holders and caches the last source and cell.
 *
 * <p>A non-null answer bypasses the seeded corner-distance calculation because it can't change the result.
 * Mixed cells and calls outside the scope continue through the original lookup. The optimization plugin
 * can disable this hook independently of surface-rule traversal.
 */
@Mixin(BiomeManager.class)
public abstract class SurfaceBiomeLookupMixin {

    @Shadow @Final private long biomeZoomSeed;

    @Shadow
    @Final
    private BiomeManager.NoiseBiomeSource noiseBiomeSource;

    @Unique
    private boolean rtg;

    @Inject(method = "<init>", at = @At("RETURN"))
    public void rtg$init(final BiomeManager.NoiseBiomeSource noiseBiomeSource, final long seed, CallbackInfo ci) {
        rtg = GenerationIdentity.rtg(noiseBiomeSource);
    }

    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true)
    private void rtg$uniformSurfaceBiome(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> result) {

        if (rtg) {
            var biome = ScrollCachedBlendedJitteredBiomeSampler.Multi.CURRENT.get().sample(pos.getX(), pos.getY(), pos.getZ(), biomeZoomSeed, noiseBiomeSource);
            result.setReturnValue(biome);
            return;
        }

        SurfaceBiomeLookup lookup = SurfaceBiomeLookup.CURRENT.get();
        if (lookup != null) {
            Holder<Biome> biome = lookup.uniformBiome(noiseBiomeSource, pos);
            if (biome != null) {
                result.setReturnValue(biome);
            }
        }
    }
}
