package com.whichonespink.rtg.workbench.diagnostics.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.workbench.diagnostics.ProfilingEvents;

/**
 * Measures the client's complete runTick call for slow-frame profiling.
 *
 * <p>The duration includes frame pacing as well as rendering and other work in that call.
 * It's not GPU rendering time. Disabled profiling delegates directly to the original method.</p>
 */
@Mixin(Minecraft.class)
public abstract class FrameDiagnosticsMixin {

    @WrapMethod(method = "runTick")
    private void rtg$measureFrame(boolean renderLevel, Operation<Void> original) {

        if (!ProfilingEvents.frameEnabled()) {
            original.call(renderLevel);
            return;
        }

        ProfilingEvents.SlowFrame frame = new ProfilingEvents.SlowFrame();
        frame.renderLevel = renderLevel;
        frame.begin();
        try {
            original.call(renderLevel);
        }
        finally {
            frame.end();
            if (frame.shouldCommit()) {
                frame.commit();
            }
        }
    }
}
