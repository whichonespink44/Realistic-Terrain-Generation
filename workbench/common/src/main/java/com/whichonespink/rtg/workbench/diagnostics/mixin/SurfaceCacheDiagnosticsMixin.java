package com.whichonespink.rtg.workbench.diagnostics.mixin;

import java.util.function.Supplier;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.whichonespink.rtg.surface.biome.SurfaceBiomeCache;
import com.whichonespink.rtg.workbench.diagnostics.CacheDiagnostics;

/**
 * Counts surface-biome cache lookups, misses, replacements and context resets.
 *
 * <p>Misses are observed when the lookup supplier runs, and an occupied slot also counts
 * as a replacement. Clearing the cache array counts as a reset. All wrapped operations still
 * run normally, with counters supplied by CacheDiagnostics.</p>
 */
@Mixin(SurfaceBiomeCache.class)
public abstract class SurfaceCacheDiagnosticsMixin {

    @Inject(method = "get", at = @At("HEAD"))
    private void query(Object sampler, Object settings, int x, int z, Supplier<String> lookup,
                       CallbackInfoReturnable<String> cir) {

        var c = CacheDiagnostics.counts();
        if (c != null) {
            c.surfaceQueries++;
        }
    }

    @WrapOperation(method = "get", at = @At(value = "INVOKE",
        target = "Ljava/util/Arrays;fill([Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void reset(Object[] array, Object value, Operation<Void> op) {

        var c = CacheDiagnostics.counts();
        if (c != null) {
            c.surfaceResets++;
        }

        op.call(array, value);
    }

    @WrapOperation(method = "get", at = @At(value = "INVOKE",
        target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"))
    private Object miss(Supplier<?> supplier, Operation<Object> op, @Local String value) {

        var c = CacheDiagnostics.counts();
        if (c != null) {
            c.surfaceMisses++;
            if (value != null) {
                c.surfaceReplacements++;
            }
        }

        return op.call(supplier);
    }
}
