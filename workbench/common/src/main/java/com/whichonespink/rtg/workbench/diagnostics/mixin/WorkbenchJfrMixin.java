package com.whichonespink.rtg.workbench.diagnostics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import jdk.jfr.Recording;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.util.profiling.jfr.JfrProfiler;

import com.whichonespink.rtg.workbench.diagnostics.ProfilingEvents;

/**
 * Adjusts vanilla's JFR recording before it starts to include Workbench profiling events.
 *
 * <p>Expanded profiling can be disabled with rtg.disableExpandedProfiling. Heap-census events
 * are disabled unless rtg.profileHeapCensus is enabled, independently of the expanded settings.</p>
 */
@Mixin(JfrProfiler.class)
public abstract class WorkbenchJfrMixin {

    @WrapOperation(method = "start(Ljava/io/Reader;Lnet/minecraft/util/profiling/jfr/Environment;)Z",
        at = @At(value = "INVOKE", target = "Ljdk/jfr/Recording;start()V"))
    private void rtg$configureRecording(Recording recording, Operation<Void> original) {

        if (!Boolean.getBoolean("rtg.profileHeapCensus")) {
            recording.disable("jdk.ObjectCount");
            recording.disable("jdk.ObjectCountAfterGC");
        }

        if (!Boolean.getBoolean("rtg.disableExpandedProfiling")) {
            ProfilingEvents.configure(recording);
        }

        original.call(recording);
    }
}
