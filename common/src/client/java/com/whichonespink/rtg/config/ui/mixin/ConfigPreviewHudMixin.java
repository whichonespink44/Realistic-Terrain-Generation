package com.whichonespink.rtg.config.ui.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.config.ui.ColourPreview;

/**
 * Draws the return-to-editor reminder while an in-world config colour preview is active.
 *
 * <p>The hint is added after the normal HUD rendering. ColourPreview owns the active state, so this hook
 * doesn't alter the preview or handle input.
 */
@Mixin(Hud.class)
public abstract class ConfigPreviewHudMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void rtg$previewReminder(GuiGraphicsExtractor graphics, DeltaTracker delta, CallbackInfo callback) {

        if (ColourPreview.active()) {
            graphics.text(Minecraft.getInstance().font,
                Component.translatable("rtg.config.colour.preview_hint"), 8, 8, 0xffffffff, true);
        }
    }
}
