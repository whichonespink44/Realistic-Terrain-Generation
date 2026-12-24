package com.whichonespink.rtg.terrain.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.chunk.status.ChunkStep;

@Mixin(WorldGenRegion.class)
public interface RegionStepAccessor {

    @Accessor("generatingStep")
    ChunkStep rtg$generatingStep();
}
