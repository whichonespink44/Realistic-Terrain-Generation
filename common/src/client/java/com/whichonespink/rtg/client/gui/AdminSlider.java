package com.whichonespink.rtg.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

/**
 * Supplies the shared flat track, handle and label rendering for settings sliders.
 *
 * <p>AbstractSliderButton retains the normal slider input behaviour. Subclasses translate its normalized
 * value into a setting and update the label. This class only draws the control, including its disabled and
 * keyboard-focus states.
 */
public abstract class AdminSlider extends AbstractSliderButton {

    protected AdminSlider(int x, int y, int width, int height, Component label, double value) {

        super(x, y, width, height, label, value);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        int x = getX();
        int y = getY();
        int width = getWidth();
        int centre = y + getHeight() - 5;
        int handle = x + 4 + (int) Math.round(value * Math.max(0, width - 8));
        graphics.fill(x, centre - 2, x + width, centre + 2, AdminTheme.COFFEE);
        graphics.fill(x, centre - 2, handle, centre + 2, AdminTheme.CANVAS);
        graphics.fill(handle - 3, centre - 4, handle + 3, centre + 4, active ? AdminTheme.ALMOND : AdminTheme.COPPER);
        graphics.outline(handle - 3, centre - 4, 6, 8, AdminTheme.CANVAS);
        if (isFocused()) {
            graphics.outline(handle - 5, centre - 6, 10, 12, AdminTheme.CANVAS);
        }

        var font = Minecraft.getInstance().font;
        graphics.text(font, font.plainSubstrByWidth(getMessage().getString(), width), x, y,
            AdminTheme.PANEL_TEXT, false);
        handleCursor(graphics);
    }
}
