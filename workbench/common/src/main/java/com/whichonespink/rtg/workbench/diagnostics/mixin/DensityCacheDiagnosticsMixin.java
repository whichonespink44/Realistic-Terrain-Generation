package com.whichonespink.rtg.workbench.diagnostics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.world.level.levelgen.DensityFunction;

import com.whichonespink.rtg.generation.noise.ChunkHorizontalCache;
import com.whichonespink.rtg.generation.noise.ExactHorizontalCache;
import com.whichonespink.rtg.workbench.diagnostics.CacheDiagnostics;

/**
 * Counts lookups and misses in RTG's exact and chunk-local horizontal density caches.
 *
 * <p>A lookup is counted at compute entry. Calling the underlying density function counts
 * as a miss. Counters belong to CacheDiagnostics' active session and don't alter cache results.</p>
 */
@Mixin({ExactHorizontalCache.class, ChunkHorizontalCache.class})
public abstract class DensityCacheDiagnosticsMixin {

    @Inject(method = "compute", at = @At("HEAD"))
    private void query(DensityFunction.FunctionContext context, CallbackInfoReturnable<Double> cir) {

        var c = CacheDiagnostics.counts();
        if (c != null) {
            c.densityQueries++;
        }
    }

    @WrapOperation(method = "compute", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/DensityFunction;compute(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"))
    private double miss(DensityFunction function, DensityFunction.FunctionContext context, Operation<Double> op) {

        var c = CacheDiagnostics.counts();
        if (c != null) {
            c.densityMisses++;
        }

        return op.call(function, context);
    }
}
