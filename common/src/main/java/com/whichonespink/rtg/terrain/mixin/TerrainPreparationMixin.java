package com.whichonespink.rtg.terrain.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.BelowZeroRetrogen;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.TerrainPreparationRuntime;

@Mixin(NoiseBasedChunkGenerator.class)
public abstract class TerrainPreparationMixin {

    @Inject(method = "doCreateBiomes", at = @At("HEAD"), cancellable = true)
    private void rtg$deferPreparation(Blender blender, RandomState random, StructureManager structures,
                                      ChunkAccess chunk, CallbackInfo callback) {

        if (!TerrainPreparationRuntime.active().deferDuringBiomes() || !blender.isEmpty()) {
            return;
        }

        var generator = (NoiseBasedChunkGenerator) (Object) this;
        if (!GenerationIdentity.rtg(generator)) {
            return;
        }

        // Keep the biome resolvers while deferring the chunk density graph until terrain filling.
        var resolver = BelowZeroRetrogen.getBiomeResolver(blender.getBiomeResolver(generator.getBiomeSource()), chunk);
        chunk.fillBiomesFromNoise(resolver, random.sampler());
        callback.cancel();
    }

    @Inject(method = "applyCarvers", at = @At("RETURN"))
    private void rtg$releasePreparation(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
                                        StructureManager structures, ChunkAccess chunk, CallbackInfo callback) {

        if (TerrainPreparationRuntime.active().releaseAfterCarving()
            && GenerationIdentity.rtg((NoiseBasedChunkGenerator) (Object) this)) {
            // Later consumers can still request a fresh NoiseChunk through getOrCreateNoiseChunk.
            ((NoiseChunkAccessor) chunk).rtg$setNoiseChunk(null);
        }
    }
}
