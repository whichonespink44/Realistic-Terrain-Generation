package com.whichonespink.rtg.workbench.diagnostics.mixin;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.server.level.WorldGenRegion;

import com.whichonespink.rtg.Rtg;

/**
 * Adds caller traces to vanilla warnings about terrain reads outside the write zone.
 *
 * <p>Only failed boundary checks reach this hook. It doesn't probe terrain itself or suppress
 * vanilla's warning. Extra traces are limited to eight for the entire launch, not per world.</p>
 */
@Mixin(WorldGenRegion.class)
public abstract class TerrainReadDiagnosticsMixin {

    @Unique
    private static final AtomicInteger RTG_READ_TRACES = new AtomicInteger();
    @Shadow
    @Final
    private int centerChunkX;
    @Shadow
    @Final
    private int centerChunkZ;
    @Shadow
    private Supplier<String> currentlyGenerating;

    @Inject(method = "warnIfReadOutsideWriteZone", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/util/Util;logAndPauseIfInIde(Ljava/lang/String;)V"))
    private void rtg$traceUnsafeRead(int chunkX, int chunkZ, CallbackInfo callback) {

        // Trace failed boundary checks without probing terrain from the diagnostic.
        if (RTG_READ_TRACES.get() >= 8) {
            return;
        }

        int trace = RTG_READ_TRACES.incrementAndGet();
        if (trace > 8) {
            return;
        }

        String feature = "unknown";
        if (currentlyGenerating != null) {
            feature = currentlyGenerating.get();
        }

        Rtg.LOGGER.warn("Unsafe terrain read trace {}/8: reading [{}, {}], generating [{}, {}], feature={}",
            trace, chunkX, chunkZ, centerChunkX, centerChunkZ, feature,
            new Throwable("Worldgen terrain read caller"));
        if (trace == 8) {
            Rtg.LOGGER.warn("Terrain read trace limit reached for this launch; native warnings remain enabled.");
        }
    }
}
