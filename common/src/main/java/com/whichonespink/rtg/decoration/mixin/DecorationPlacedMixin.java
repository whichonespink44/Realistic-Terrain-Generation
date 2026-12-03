package com.whichonespink.rtg.decoration.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.nativefeature.NativeFeatureAccess;

/**
 * Tracks the placed-feature identity while native biome-checked placement runs.
 *
 * <p>The registry id is preferred, with generator-local attachment ids as a fallback. Configured-feature
 * hooks use this identity through ChunkDecorationContext to apply recipe policy at the placement position.
 *
 * <p>Nested calls restore the previous identity in a finally block. Without an active decoration context,
 * the original placement call runs unchanged.
 */
@Mixin(PlacedFeature.class)
public class DecorationPlacedMixin {

    @WrapMethod(method = "placeWithBiomeCheck")
    private boolean rtg$identity(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos,
                                 Operation<Boolean> original) {

        var frame = ChunkDecorationContext.CURRENT.get();
        if (frame == null) {
            return original.call(level, generator, random, pos);
        }

        var previous = frame.feature;
        var id = level.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE).getKey((PlacedFeature) (Object) this);
        frame.feature = id == null ? null : id.toString();
        if (id == null) {
            frame.feature = ((NativeFeatureAccess) generator).rtg$attachmentId((PlacedFeature) (Object) this);
        }

        try {
            return original.call(level, generator, random, pos);
        }
        finally {
            frame.feature = previous;
        }
    }
}
