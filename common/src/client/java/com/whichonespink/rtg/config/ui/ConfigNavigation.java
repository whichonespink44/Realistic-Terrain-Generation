package com.whichonespink.rtg.config.ui;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;

/**
 * Lays out the persistent primary and secondary tabs shared by configuration screens.
 *
 * <p>Each item supplies its ID, label and action. The caller owns the selected section and screen changes.
 * Secondary tabs wrap to fit the width, and short windows use a more compact layout. The returned
 * position marks where the screen can begin its own controls.
 */
final class ConfigNavigation {

    record Item(String id, Component title, Button.OnPress action) {

    }

    private ConfigNavigation() {

    }

    static int build(int width, int height, List<Item> primary, String section, List<Item> secondary,
                     String selected, Consumer<Button> add) {

        boolean compact = height < 360;
        int rowHeight = compact ? 20 : 24;
        int y = tabs(width, compact ? 22 : 32, primary, section, 4, rowHeight, add);
        if (!secondary.isEmpty()) {
            int columns = Math.max(3, (width - 32) / 110);
            y = tabs(width, y + (compact ? 2 : 4), secondary, selected, columns, rowHeight, add);
        }

        return y + (compact ? 6 : 12);

    }

    static int tabs(int width, int y, List<Item> items, String selected, int columns, int rowHeight,
                    Consumer<Button> add) {

        columns = Math.min(columns, items.size());
        int size = (width - 32 - (columns - 1) * 4) / columns;
        for (int index = 0; index < items.size(); index++) {
            Item item = items.get(index);
            var button = new AdminButton(item.title(), item.action(), 16 + (index % columns) * (size + 4),
                y + (index / columns) * rowHeight, size, rowHeight - 2, AdminButton.Kind.TAB).selected(item.id().equals(selected));
            button.setTooltip(Tooltip.create(item.title()));
            add.accept(button);
        }

        return y + ((items.size() + columns - 1) / columns) * rowHeight;
    }
}
