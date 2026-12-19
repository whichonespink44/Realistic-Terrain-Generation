package com.whichonespink.rtg.workbench.editor;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

public abstract class WorkbenchSlider extends AbstractSliderButton {

    protected WorkbenchSlider(int x, int y, int width, int height, Component message, double value) {

        super(x, y, width, height, message, value);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        int handle = getX() + (int) Math.round(value * (getWidth() - HANDLE_WIDTH));
        boolean highlight = active && isHoveredOrFocused();
        graphics.fill(getX(), getY(), getRight(), getBottom(), 0xFF1A1F1F);
        graphics.fill(getX(), getY(), handle + HANDLE_WIDTH / 2, getBottom(), active ? 0xFF354833 : 0xFF29302D);
        graphics.outline(getX(), getY(), getWidth(), getHeight(), highlight ? 0xFFB5D988 : 0xFF52605B);
        graphics.fill(handle + 2, getY() + 2, handle + HANDLE_WIDTH - 2, getBottom() - 2,
            highlight ? 0xFF88A467 : 0xFF627653);

        var font = Minecraft.getInstance().font;
        var label = WorkbenchText.label(getMessage().getString());
        var text = WorkbenchText.fit(font, label, getWidth() - 6);
        graphics.text(font, text, getX() + (getWidth() - font.width(text)) / 2, getY() + (getHeight() - 8) / 2,
            active ? 0xFFEEF2ED : 0xFF95A39F, false);
        handleCursor(graphics);
    }
}
