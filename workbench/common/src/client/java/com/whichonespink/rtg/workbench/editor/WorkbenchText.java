package com.whichonespink.rtg.workbench.editor;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

public final class WorkbenchText {

    private static final Style STYLE = Style.EMPTY.withFont(
        new FontDescription.Resource(Identifier.parse("rtg:workbench")));

    private static final Style HEADING = Style.EMPTY.withFont(
        new FontDescription.Resource(Identifier.parse("rtg:workbench_heading")));

    private WorkbenchText() {

    }

    public static Component label(String value) {

        return Component.literal(value).setStyle(STYLE);
    }

    public static FormattedCharSequence fit(Font font, String text, int width) {

        return fit(font, label(text), width);
    }

    static FormattedCharSequence fit(Font font, Component text, int width) {

        if (font.width(text) <= width) {
            return text.getVisualOrderText();
        }

        return Language.getInstance().getVisualOrder(font.substrByWidth(text, Math.max(0, width)));
    }

    public static void heading(GuiGraphicsExtractor graphics, Font font, String value, int x, int y, int width,
                               int colour) {

        var text = Component.literal(value).setStyle(HEADING);
        graphics.text(font, fit(font, text, width), x, y, colour, false);
    }
}
