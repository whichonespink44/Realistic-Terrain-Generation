package com.whichonespink.rtg.generation.mixin;

import java.util.OptionalInt;
import java.util.function.Predicate;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.apache.commons.lang3.mutable.MutableObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.noise.StructureHeightCache;
import com.whichonespink.rtg.generation.noise.StructureNoiseCache;

/**
 * Leases prepared NoiseChunks for RTG structure column queries.
 *
 * <p>Within an active StructureHeightCache scope, the constructor hook asks StructureNoiseCache for a
 * compatible sampler. Vanilla still walks the column. A query is marked complete only after that walk
 * returns successfully, allowing the cache to discard samplers from failed queries.
 *
 * <p>Without the scope, or with sampler reuse disabled, the original construction path is retained.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class StructureNoiseQueryMixin {

    @WrapMethod(method = "iterateNoiseColumn")
    private OptionalInt rtg$preparedColumn(LevelHeightAccessor accessor, RandomState random, int x, int z,
                                           MutableObject<NoiseColumn> column, Predicate<BlockState> predicate,
                                           Operation<OptionalInt> original) {

        StructureHeightCache cache = StructureHeightCache.current();
        NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) (Object) this;
        if (cache == null || !(generator.getBiomeSource() instanceof RtgBiomeSource)
            || Boolean.getBoolean("rtg.disableStructureNoiseReuse")) {
            return original.call(accessor, random, x, z, column, predicate);
        }

        try (StructureNoiseCache.Query query = cache.noise().openQuery()) {
            OptionalInt result = original.call(accessor, random, x, z, column, predicate);
            query.complete();
            return result;
        }
    }

    @WrapOperation(method = "iterateNoiseColumn", at = @At(value = "NEW",
        target = "net/minecraft/world/level/levelgen/NoiseChunk"))
    private NoiseChunk rtg$reusePreparation(int count, RandomState random, int x, int z, NoiseSettings noise,
                                            DensityFunctions.BeardifierOrMarker beardifier,
                                            NoiseGeneratorSettings settings, Aquifer.FluidPicker fluids,
                                            Blender blender,
                                            Operation<NoiseChunk> original) {

        return StructureNoiseCache.acquire(count, random, x, z, noise, beardifier, settings, fluids, blender, original);
    }
}
