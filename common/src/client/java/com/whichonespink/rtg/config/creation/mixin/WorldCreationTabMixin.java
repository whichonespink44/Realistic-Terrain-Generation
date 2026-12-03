package com.whichonespink.rtg.config.creation.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.creation.CreationSettingsScreen;

/**
 * Connects Minecraft's world-type customization button to RTG's creation controls.
 *
 * <p>The button uses the RTG Settings label when the selected Overworld has an RTG biome source. Opening it
 * then shows CreationSettingsScreen. Other world types retain Minecraft's preset editor path.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.worldselection.CreateWorldScreen$WorldTab")
public abstract class WorldCreationTabMixin {

    @Shadow
    @Final
    private Button customizeTypeButton;
    @Shadow
    @Final
    private CreateWorldScreen this$0;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void rtg$settingsButton(CreateWorldScreen parent, CallbackInfo callback) {

        parent.getUiState().addListener(this::rtg$updateButton);
        rtg$updateButton(parent.getUiState());
    }

    private void rtg$updateButton(WorldCreationUiState state) {

        if (state.getSettings().selectedDimensions().overworld().getBiomeSource() instanceof RtgBiomeSource) {
            customizeTypeButton.active = true;
            customizeTypeButton.setMessage(Component.translatable("rtg.config.title"));
        }
        else {
            customizeTypeButton.setMessage(Component.translatable("selectWorld.customizeType"));
        }
    }

    @Inject(method = "openPresetEditor", at = @At("HEAD"), cancellable = true)
    private void rtg$openSettings(CallbackInfo callback) {

        if (this$0.getUiState().getSettings().selectedDimensions().overworld().getBiomeSource() instanceof RtgBiomeSource) {
            Minecraft.getInstance().setScreenAndShow(new CreationSettingsScreen(this$0));
            callback.cancel();
        }
    }
}
