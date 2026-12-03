package com.whichonespink.rtg.config.ui.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;

import com.whichonespink.rtg.config.ui.ColourPreview;

/**
 * Returns to the config editor when Minecraft tries to open the pause menu during colour preview.
 *
 * <p>ColourPreview only accepts the return when its original world is still active and no screen is open.
 * If it accepts, this hook cancels the pause-menu action. Otherwise Minecraft continues normally.
 */
@Mixin(Minecraft.class)
public abstract class ConfigPreviewMixin {

    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true)
    private void rtg$returnFromColourPreview(boolean pauseOnly, CallbackInfo callback) {

        if (ColourPreview.returnToEditor()) {
            callback.cancel();
        }
    }
}
