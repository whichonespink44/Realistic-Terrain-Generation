package com.whichonespink.rtg.workbench.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.workbench.editor.WorkbenchText;

public final class SelectorButton extends Button {

    private record Toggle(Runnable action) implements OnPress {

        @Override
        public void onPress(Button button) {

            action.run();
        }
    }

    private boolean expanded;

    public SelectorButton(Component label, int x, int y, int width, Runnable action) {

        super(x, y, width, 20, label, new Toggle(action), DEFAULT_NARRATION);
    }

    public void expanded(boolean value) {

        expanded = value;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics, int mx, int my, float dt) {

        var font = Minecraft.getInstance().font;
        int edge = expanded || isHoveredOrFocused() ? 0xFFB5D988 : 0xFF54605E;
        graphics.fill(getX(), getY(), getRight(), getBottom(), 0xFF2A3130);
        graphics.outline(getX(), getY(), getWidth(), getHeight(), edge);
        var text = WorkbenchText.fit(font, getMessage().getString(), getWidth() - 28);
        graphics.text(font, text, getX() + 7, getY() + 6, 0xFFEEF2ED, false);
        chevron(graphics, getRight() - 11, getY(), expanded);
    }

    public static void chevron(GuiGraphicsExtractor graphics, int centre, int top, boolean expanded) {

        for (int i = 0; i < 4; i++) {
            int y = top + (expanded ? 11 - i : 8 + i);
            graphics.fill(centre - 4 + i, y, centre - 2 + i, y + 1, 0xFFB5D988);
            graphics.fill(centre + 2 - i, y, centre + 4 - i, y + 1, 0xFFB5D988);
        }
    }
}
