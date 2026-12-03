package com.whichonespink.rtg.workbench.world.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;

import com.whichonespink.rtg.platform.RtgPlatform;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Adds Workbench's Apply & Regenerate action to the development world-selection screen.
 *
 * <p>The button follows the selected save's availability and Workbench's busy state.
 * WorldRegeneration performs the RTG-specific checks and confirmation after it's clicked.</p>
 */
@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {

    @Shadow
    private WorldSelectionList list;
    @Shadow
    @Final
    private HeaderAndFooterLayout layout;
    @Unique
    private Button rtg$regenerate;

    @ModifyArg(method = "createFooterButtons", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/layouts/HeaderAndFooterLayout;addToFooter(Lnet/minecraft/client/gui/layouts/LayoutElement;)Lnet/minecraft/client/gui/layouts/LayoutElement;"), index = 0)
    private LayoutElement rtg$footer(LayoutElement element) {

        if (!RtgPlatform.isDevelopmentEnvironment()) {
            return element;
        }

        rtg$regenerate = Button.builder(Component.literal("Workbench: Apply & Regenerate"),
            button -> list.getSelectedOpt().ifPresent(
                entry -> WorldRegeneration.requestSelected(Minecraft.getInstance(),
                    entry.getLevelSummary().getLevelId(), (Screen) (Object) this))).width(308).build();
        rtg$regenerate.active = false;
        ((GridLayout) element).addChild(rtg$regenerate, 2, 0, 1, 4);
        layout.setFooterHeight(84);
        return element;
    }

    @Inject(method = "updateButtonStatus", at = @At("TAIL"))
    private void rtg$selection(LevelSummary summary, CallbackInfo ci) {

        if (rtg$regenerate != null) {
            rtg$regenerate.active = summary != null && summary.primaryActionActive() && !summary.isLocked() && !WorldRegeneration.busy();
        }
    }
}
