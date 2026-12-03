package com.whichonespink.rtg.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Provides the shared opaque canvas, header, footer and card styling for RTG's settings screens.
 *
 * <p>Subclasses add panels and widgets, or replace the canvas to draw a popup over their parent. The normal
 * Minecraft background and world blur are suppressed here. World preview is a separate flow that hides the
 * editor, rather than rendering the world through this canvas.
 */
public abstract class AdminScreen extends Screen {

    protected AdminScreen(Component title) {

        super(title);
    }

    public int modalTop() {

        return 90;
    }

    protected void extractPanels(GuiGraphicsExtractor graphics) {

    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        // The editor supplies its own opaque canvas without a world blur.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        extractCanvas(graphics, mouseX, mouseY, delta);
        extractPanels(graphics);
        super.extractRenderState(graphics, mouseX, mouseY, delta);
    }

    protected void extractCanvas(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        graphics.fill(0, 0, width, height, AdminTheme.CANVAS);
        graphics.fill(0, 0, width, 30, AdminTheme.COFFEE);
        graphics.fill(0, height - 35, width, height, AdminTheme.COFFEE);
        graphics.fill(0, height - 36, width, height - 35, AdminTheme.TAN);
    }

    protected void card(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {

        graphics.fill(x, y, x + width, y + height, AdminTheme.PANEL);
        graphics.fill(x, y + height - 1, x + width, y + height, AdminTheme.COFFEE);
    }
}
