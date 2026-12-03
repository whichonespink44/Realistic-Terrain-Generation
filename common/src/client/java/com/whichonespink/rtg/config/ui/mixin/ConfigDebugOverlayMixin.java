package com.whichonespink.rtg.config.ui.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;

import com.whichonespink.rtg.config.ui.ConfigPanel;

/**
 * Suppresses Minecraft's debug overlay while a ConfigPanel is the active screen.
 *
 * <p>The render hook hides debug text, and the visibility hooks hide charts and the lightmap preview.
 * Stored debug preferences aren't changed, so the usual display resumes when the config screen closes.
 */
@Mixin(DebugScreenOverlay.class)
public abstract class ConfigDebugOverlayMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void rtg$hideConfigDebugText(GuiGraphicsExtractor graphics, CallbackInfo callback) {

        if (Minecraft.getInstance().gui.screen() instanceof ConfigPanel) {
            callback.cancel();
        }
    }

    @Inject(method = {"showDebugScreen", "showProfilerChart", "showNetworkCharts", "showFpsCharts",
        "showLightmapTexture"}, at = @At("HEAD"), cancellable = true)
    private void rtg$hideConfigDebugCharts(CallbackInfoReturnable<Boolean> callback) {

        if (Minecraft.getInstance().gui.screen() instanceof ConfigPanel) {
            callback.setReturnValue(false);
        }
    }
}
