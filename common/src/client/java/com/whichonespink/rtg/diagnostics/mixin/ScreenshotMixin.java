package com.whichonespink.rtg.diagnostics.mixin;

import java.io.File;
import java.util.function.Consumer;

import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.diagnostics.ScreenshotDiagnostics;

/**
 * Wraps Minecraft's screenshot result callback to attach optional RTG diagnostic metadata.
 *
 * <p>ScreenshotDiagnostics checks whether capture is enabled and supported, returning the original callback
 * otherwise. Minecraft still saves the image normally. Metadata is added only after a successful save
 * identifies the resulting PNG.
 */
@Mixin(Screenshot.class)
public abstract class ScreenshotMixin {

    @ModifyVariable(method = "grab(Ljava/io/File;Ljava/lang/String;Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V", at = @At("HEAD"), argsOnly = true)
    private static Consumer<Component> rtg$metadata(Consumer<Component> original, File directory, String name,
                                                    RenderTarget target, int scale, Consumer<Component> callback) {

        return ScreenshotDiagnostics.attach(directory, original);
    }
}
