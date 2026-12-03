package com.whichonespink.rtg.config.ui;

import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Shows a compact confirmation dialog over the owning screen.
 *
 * <p>The panel is sized from its wrapped text and centred in the window. Confirming returns to the parent
 * before reporting true to the callback. Cancelling or closing reports false instead. The caller decides
 * what action to perform, so this screen doesn't discard or reset settings itself.
 */
class ConfigConfirmScreen extends AdminScreen implements ConfigPanel {

    private final Consumer<Boolean> answer;
    private final Component explanation;
    private final Component confirmLabel;
    private final Screen parent;
    private int top;
    private int left;
    private int panelWidth;
    private int panelHeight;
    private int titleHeight;

    ConfigConfirmScreen(Screen parent, Consumer<Boolean> answer, Component title, Component explanation) {

        this(parent, answer, title, explanation, Component.translatable("rtg.config.reset"));
    }

    ConfigConfirmScreen(Screen parent, Consumer<Boolean> answer, Component title, Component explanation,
                        Component confirmLabel) {

        super(title);
        this.parent = parent;
        this.answer = answer;
        this.explanation = explanation;
        this.confirmLabel = confirmLabel;
    }

    @Override
    protected void init() {

        if (parent.width != width || parent.height != height) {
            parent.resize(width, height);
        }

        parent.clearFocus();
        panelWidth = Math.min(420, width - 32);
        int textWidth = panelWidth - 32;
        titleHeight = font.split(title, textWidth).size() * 12;
        int explanationHeight = font.split(explanation, textWidth).size() * 12;
        panelHeight = 16 + titleHeight + 12 + explanationHeight + 20 + 24 + 16;
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        int buttonWidth = (textWidth - 8) / 2;
        int buttonY = top + panelHeight - 40;
        addRenderableWidget(new AdminButton(confirmLabel, this::confirm,
            left + 16, buttonY, buttonWidth, 24, AdminButton.Kind.PRIMARY));
        addRenderableWidget(new AdminButton(Component.translatable("rtg.config.colour.cancel"), this::cancel,
            left + 24 + buttonWidth, buttonY, buttonWidth, 24, AdminButton.Kind.ACTION));
    }

    @Override
    protected void extractCanvas(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(0, 0, width, height, 0x88000000);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, AdminTheme.ALMOND);
        graphics.outline(left, top, panelWidth, panelHeight, AdminTheme.COPPER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        super.extractRenderState(graphics, x, y, delta);
        int lineY = top + 16;
        for (var line : font.split(title, panelWidth - 32)) {
            graphics.text(font, line, left + (panelWidth - font.width(line)) / 2, lineY,
                AdminTheme.CANVAS, false);
            lineY += 12;
        }

        lineY = top + 16 + titleHeight + 12;
        for (var line : font.split(explanation, panelWidth - 32)) {
            graphics.text(font, line, left + 16, lineY, AdminTheme.CANVAS, false);
            lineY += 12;
        }
    }

    private void confirm(Button button) {

        minecraft.setScreenAndShow(parent);
        answer.accept(true);
    }

    private void cancel(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        minecraft.setScreenAndShow(parent);
        answer.accept(false);
    }

    @Override
    public boolean isPauseScreen() {

        return true;
    }
}
