package com.whichonespink.rtg.generation.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.levelgen.NoiseChunk;

import com.whichonespink.rtg.generation.noise.StructureNoiseCache;

/**
 * Prevents stale CacheOnce hits when a structure query reuses a NoiseChunk.
 *
 * <p>During the first-cell initialization of a reused sampler, the interpolation counter advances from
 * its previous value instead of restarting. Fresh samplers retain vanilla's assigned counter value.
 */
@Mixin(NoiseChunk.class)
public abstract class StructureNoiseCounterMixin {

    @Shadow
    private long interpolationCounter;

    @WrapOperation(method = "initializeForFirstCellX", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/levelgen/NoiseChunk;interpolationCounter:J", opcode = Opcodes.PUTFIELD))
    private void rtg$advanceReusedCounter(NoiseChunk chunk, long value, Operation<Void> original) {

        // CacheOnce keys must not collide with a previous column in this sampler.
        if (StructureNoiseCache.reusing(chunk)) {
            value = interpolationCounter + 1;
        }

        original.call(chunk, value);
    }
}
