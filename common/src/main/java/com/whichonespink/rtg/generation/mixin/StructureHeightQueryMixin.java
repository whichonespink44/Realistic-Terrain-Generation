package com.whichonespink.rtg.generation.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.noise.StructureHeightCache;

/**
 * Reuses base-height results while an RTG structure height-cache scope is active.
 *
 * <p>Each lookup checks the generator, random state and height accessor before consulting the cache.
 * A miss still calls vanilla, then checks the context again because nested queries may have changed it.
 * Calls outside the scope retain the original height calculation.
 */
@Mixin(NoiseBasedChunkGenerator.class)
public abstract class StructureHeightQueryMixin {

    @WrapMethod(method = "getBaseHeight")
    private int rtg$cachedHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor accessor, RandomState random,
                                 Operation<Integer> original) {

        StructureHeightCache cache = StructureHeightCache.current();
        NoiseBasedChunkGenerator generator = (NoiseBasedChunkGenerator) (Object) this;
        if (cache == null || !(generator.getBiomeSource() instanceof RtgBiomeSource)) {
            return original.call(x, z, type, accessor, random);
        }

        cache.context(generator, random, accessor);
        int found = cache.get(x, z, type);
        if (found != StructureHeightCache.ABSENT) {
            return found;
        }

        int result = original.call(x, z, type, accessor, random);

        // Nested queries may have changed the active context.
        cache.context(generator, random, accessor);
        cache.put(x, z, type, result);
        return result;
    }
}
