package com.whichonespink.rtg.workbench.ui.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;

import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Hides F3 text and debug charts while the current screen implements WorkbenchPanel.
 *
 * <p>Both rendering and visibility queries are suppressed. The underlying preferences
 * aren't changed, so the usual overlay returns when the panel closes.</p>
 */
@Mixin(DebugScreenOverlay.class)
public abstract class WorkbenchDebugOverlayMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void rtg$skipDebugDrawing(GuiGraphicsExtractor graphics,
                                      org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {

        if (Minecraft.getInstance().gui.screen() instanceof WorkbenchPanel) {
            ci.cancel();
        }
    }

    @Inject(method = {"showDebugScreen", "showProfilerChart", "showNetworkCharts", "showFpsCharts", "showLightmapTexture"}, at = @At("HEAD"), cancellable = true)
    private void rtg$hideInWorkbench(CallbackInfoReturnable<Boolean> cir) {

        if (Minecraft.getInstance().gui.screen() instanceof WorkbenchPanel) {
            cir.setReturnValue(false);
        }
    }
}
