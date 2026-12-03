package com.whichonespink.rtg.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import com.whichonespink.pinklib.client.gui.PinkScrollbar;

/**
 * Draws a vertical PinkLib scrollbar using the settings screen palette.
 *
 * <p>PinkScrollbar owns the value and input handling. This class retains the configured dimensions to draw
 * a proportional thumb and hides the track when scrolling isn't needed. The owning screen still forwards
 * mouse input and uses the scrollbar value to position its content.
 */
public final class AdminScrollbar extends PinkScrollbar {

    private int x;
    private int y;
    private int length;
    private int viewport;
    private int content;

    public AdminScrollbar() {

        super(Orientation.VERTICAL);
    }

    @Override
    public void configure(int x, int y, int length, int viewport, int content) {

        super.configure(x, y, length, viewport, content);
        this.x = x;
        this.y = y;
        this.length = Math.max(THICKNESS, length);
        this.viewport = Math.max(1, viewport);
        this.content = Math.max(0, content);
    }

    @Override
    public void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {

        if (!isActive()) {
            return;
        }

        int inner = Math.max(1, length - 2);
        int thumb = Math.clamp((int) Math.round((double) inner * viewport / content), Math.min(12, inner), inner);
        int start = y + 1 + (int) Math.round((double) (inner - thumb) * value() / (content - viewport));
        graphics.fill(x, y, x + THICKNESS, y + length, AdminTheme.COFFEE);
        graphics.outline(x, y, THICKNESS, length, AdminTheme.COPPER);
        graphics.fill(x + 1, start, x + THICKNESS - 1, start + thumb, AdminTheme.TAN);
    }
}
