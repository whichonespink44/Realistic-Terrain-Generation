package com.whichonespink.rtg.surface.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * Exposes the chunk, current block coordinates and random state used by native surface rules.
 * Custom RTG conditions and material rules read these values while vanilla advances the surface walk.
 *
 * <p>The coordinates are live context state, not a captured position. Consumers that cache results must
 * key them by the coordinates they depend on and keep mutable sampling state within the applied rule.
 */
@Mixin(SurfaceRules.Context.class)
public interface SurfaceContextAccessor {

    @Invoker("getBiome")
    Holder<Biome> rtg$biome();

    @Accessor("surfaceDepth")
    int rtg$surfaceDepth();

    @Accessor("stoneDepthAbove")
    int rtg$stoneDepthAbove();

    @Accessor("chunk")
    ChunkAccess rtg$chunk();

    @Accessor("blockY")
    int rtg$y();

    @Accessor("blockX")
    int rtg$x();

    @Accessor("blockZ")
    int rtg$z();

    @Accessor("randomState")
    RandomState rtg$random();
}
