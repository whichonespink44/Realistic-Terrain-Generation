package com.whichonespink.rtg.terrain.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.LevelChunk;

import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.surface.biome.RegionBiomeSamples;
import com.whichonespink.rtg.surface.biome.ScrollCachedBlendedJitteredBiomeSampler;

@Mixin(BiomeManager.class)
public abstract class BiomeZoomMixin {

    @Unique
    private RegionBiomeSamples rtg$samples;

    @Unique
    private long rtg$zoomSeed;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void rtg$bindRegion(BiomeManager.NoiseBiomeSource source, long seed, CallbackInfo callback) {

        if (source instanceof WorldGenRegion region && region.getChunkSource() instanceof ServerChunkCache cache
            && GenerationIdentity.rtg(cache.getGenerator())) {
            var access = (RegionStepAccessor) region;
            var dependencies = access.rtg$generatingStep().directDependencies();
            rtg$samples = new RegionBiomeSamples(region, dependencies, access.rtg$center() instanceof LevelChunk);
            rtg$zoomSeed = seed;
        }
    }

    // The eight-corner surface shortcut only applies to vanilla zoom.
    @Inject(method = "getBiome", at = @At("HEAD"), cancellable = true, order = 900)
    private void rtg$weightedBiome(BlockPos pos, CallbackInfoReturnable<Holder<Biome>> result) {

        if (rtg$samples != null) {
            var sampler = ScrollCachedBlendedJitteredBiomeSampler.Multi.CURRENT.get();
            result.setReturnValue(sampler.sample(pos.getX(), pos.getY(), pos.getZ(), rtg$zoomSeed, rtg$samples));
        }
    }
}
