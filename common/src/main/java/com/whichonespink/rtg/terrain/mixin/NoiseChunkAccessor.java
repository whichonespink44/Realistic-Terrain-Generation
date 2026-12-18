package com.whichonespink.rtg.terrain.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.NoiseChunk;

@Mixin(ChunkAccess.class)
public interface NoiseChunkAccessor {

    @Accessor("noiseChunk")
    void rtg$setNoiseChunk(NoiseChunk value);
}
