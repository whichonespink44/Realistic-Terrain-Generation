package com.whichonespink.rtg.config.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Displays a longer status or review message over its parent settings screen.
 *
 * <p>The panel starts below the parent's navigation when an AdminScreen provides that boundary. Visible lines
 * are limited to the available space, with the full message also attached to the Done button as a tooltip.
 * Closing returns to the parent without changing the editing session.
 */
final class ConfigDetailsScreen extends AdminScreen implements ConfigPanel {

    private final Screen parent;
    private final Component message;
    private int top;

    ConfigDetailsScreen(Screen parent, Component message) {

        super(label("details"));
        this.parent = parent;
        this.message = message;
    }

    @Override
    protected void init() {

        if (parent.width != width || parent.height != height) {
            parent.resize(width, height);
        }

        top = parent instanceof AdminScreen admin ? admin.modalTop() : 90;
        addRenderableWidget(new AdminButton(label("done"), this::done,
            width / 2 - 60, height - 28, 120, 20, AdminButton.Kind.ACTION))
            .setTooltip(Tooltip.create(message));
    }

    private void done(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        minecraft.setScreenAndShow(parent);
    }

    @Override
    protected void extractCanvas(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(8, top, width - 8, height - 4, AdminTheme.ALMOND);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        super.extractRenderState(graphics, x, y, delta);
        graphics.centeredText(font, title, width / 2, top + 12, AdminTheme.PANEL_TEXT);
        var lines = font.split(message, width - 24);
        for (int index = 0; index < Math.min(lines.size(), (height - top - 70) / 12); index++) {
            graphics.text(font, lines.get(index), 12, top + 34 + index * 12, AdminTheme.PANEL_TEXT, false);
        }
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config." + key);
    }
}
