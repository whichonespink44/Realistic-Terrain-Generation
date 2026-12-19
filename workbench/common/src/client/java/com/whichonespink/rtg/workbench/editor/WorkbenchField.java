package com.whichonespink.rtg.workbench.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

public final class WorkbenchField extends EditBox {

    public WorkbenchField(Font font, int x, int y, int width, int height, Component message) {

        super(font, x, y, width, height, message);
        setTextShadow(false);
        setTextColor(0xFFEEF2ED);
        setTextColorUneditable(0xFF95A39F);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractWidgetRenderState(graphics, mouseX, mouseY, delta);
        if (isBordered()) {
            int border = active && isFocused() ? 0xFFB5D988 : 0xFF52605B;
            graphics.outline(getX(), getY(), getWidth(), getHeight(), border);
        }
    }
}
