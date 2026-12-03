package com.whichonespink.rtg.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;


/**
 * Renders RTG's flat buttons using visual styles for actions, navigation and stateful controls.
 *
 * <p>Minecraft's Button still handles activation and narration. The owner supplies the selected state and
 * click action. This widget draws that state but doesn't toggle a setting or navigate by itself. Labels are
 * clipped to leave room for switch tracks and selector indicators.
 */
public final class AdminButton extends Button {

    public enum Kind {

        ACTION, PRIMARY, NAVIGATION, SELECT, SWITCH, TAB, LINK
    }

    private final Kind kind;
    private boolean selected;

    public AdminButton(Component text, OnPress action, int x, int y, int width, int height, Kind kind) {

        super(x, y, width, height, text, action, DEFAULT_NARRATION);
        this.kind = kind;
    }

    public AdminButton selected(boolean value) {

        selected = value;
        return this;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        int x = getX();
        int y = getY();
        int width = getWidth();
        int height = getHeight();
        boolean hover = active && isHoveredOrFocused();
        int background = AdminTheme.OAK;
        int text = AdminTheme.CANVAS;
        if (kind == Kind.PRIMARY && active) {
            background = AdminTheme.COFFEE;
            text = AdminTheme.ALMOND;
        }
        else if (kind == Kind.NAVIGATION || kind == Kind.TAB || kind == Kind.LINK) {
            background = selected ? AdminTheme.TAN : AdminTheme.COFFEE;
            text = selected ? AdminTheme.CANVAS : AdminTheme.ALMOND;
        }
        else if (kind == Kind.SELECT) {
            background = AdminTheme.ALMOND;
        }

        if (hover) {
            background = AdminTheme.TAN;
            text = AdminTheme.CANVAS;
        }

        if (!active) {
            background = AdminTheme.COPPER;
            text = AdminTheme.CANVAS;
        }

        graphics.fill(x, y, x + width, y + height, background);
        if (kind == Kind.NAVIGATION || kind == Kind.TAB || kind == Kind.LINK) {
            if (selected) {
                if (kind == Kind.TAB) {
                    graphics.fill(x, y + height - 2, x + width, y + height, AdminTheme.ALMOND);
                }
                else {
                    graphics.fill(x, y, x + 3, y + height, AdminTheme.ALMOND);
                }
            }
        }
        else {
            graphics.outline(x, y, width, height, AdminTheme.TOFFEE);
        }

        if (isFocused()) {
            graphics.outline(x, y, width, height, text);
        }

        var font = Minecraft.getInstance().font;
        int inset = 7;
        int reserved = 0;
        if (kind == Kind.SWITCH) {
            int track = selected ? AdminTheme.COFFEE : AdminTheme.COPPER;
            graphics.fill(x + 6, y + 5, x + 32, y + height - 5, track);
            int knob = selected ? x + 22 : x + 8;
            graphics.fill(knob, y + 7, knob + 8, y + height - 7, AdminTheme.ALMOND);
            inset = 39;
        }
        else if (kind == Kind.SELECT) {
            int centre = y + height / 2;
            for (int step = 0; step < 3; step++) {
                graphics.fill(x + width - 13 + step, centre - 1 + step,
                    x + width - 12 + step, centre + step, text);
                graphics.fill(x + width - 9 - step, centre - 1 + step,
                    x + width - 8 - step, centre + step, text);
            }
            reserved = 14;
        }

        String label = font.plainSubstrByWidth(getMessage().getString(), Math.max(0, width - inset - 5 - reserved));
        int textX = x + inset;
        if (kind == Kind.ACTION || kind == Kind.PRIMARY) {
            textX = x + (width - font.width(label)) / 2;
        }

        graphics.text(font, label, textX, y + (height - 8) / 2, text, false);
    }
}
