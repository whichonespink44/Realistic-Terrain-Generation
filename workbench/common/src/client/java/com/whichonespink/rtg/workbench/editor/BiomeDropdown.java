package com.whichonespink.rtg.workbench.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;

import com.whichonespink.pinklib.client.gui.PinkScrollbar;

final class BiomeDropdown {

    private static final int ROW = 18;
    private final PinkScrollbar scroll = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final List<String> choices;
    private final List<String> matches = new ArrayList<>();
    private final int x, width, maxHeight;
    private int height;
    private final String selected;
    final EditBox search;

    BiomeDropdown(Font font, int x, int width, int screenHeight, List<String> choices, String selected) {

        this.x = x;
        this.width = width;
        this.maxHeight = ROW * Math.clamp((screenHeight - 68) / ROW, 1, 12);
        this.choices = choices;
        this.selected = selected;
        search = new WorkbenchField(font, x + 5, 36, width - 10, 18, WorkbenchText.label("Search biomes"));
        search.setHint(WorkbenchText.label("Search name or ID"));
        search.setResponder(this::filter);
        search.setFocused(true);
        filter("");
        scroll.setValue(Math.max(0, matches.indexOf(selected) * ROW - height / 2));
    }

    private void filter(String query) {

        matches.clear();
        String term = query.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        for (String id : choices) {
            String full = id.contains(":") ? id : "minecraft:" + id;
            if (full.contains(term)) {
                matches.add(id);
            }
        }

        height = Math.min(maxHeight, ROW * Math.max(1, matches.size()));
        scroll.configure(x + width - 8, 58, height, height, matches.size() * ROW);
        scroll.setValue(0);
    }

    boolean contains(double mx, double my) {

        return mx >= x && mx < x + width && my >= 31 && my < 62 + height;
    }

    private int choiceAt(double mx, double my) {

        if (mx < x + 2 || mx >= x + width - 9 || my < 58 || my >= 58 + height) {
            return -1;
        }

        int index = ((int) my - 58 + scroll.value()) / ROW;
        return index < matches.size() ? index : -1;
    }

    String click(MouseButtonEvent event, boolean twice) {

        if (event.button() != 0 || scroll.mouseClicked(event)) {
            return null;
        }

        search.mouseClicked(event, twice);
        int index = choiceAt(event.x(), event.y());
        return index < 0 ? null : matches.get(index);
    }

    void drag(MouseButtonEvent event, double dx, double dy) {

        if (!scroll.mouseDragged(event)) {
            search.mouseDragged(event, dx, dy);
        }
    }

    void release(MouseButtonEvent event) {

        scroll.mouseReleased(event);
        search.mouseReleased(event);
    }

    void scroll(double amount) {

        scroll.scrollBy((int) (-amount * ROW * 2));
    }

    void draw(GuiGraphicsExtractor graphics, Font font, int mx, int my, float dt) {

        graphics.nextStratum();
        graphics.fill(x, 31, x + width, 62 + height, 0xFF1B2020);
        graphics.outline(x, 31, width, height + 31, 0xFF617858);
        search.extractRenderState(graphics, mx, my, dt);
        graphics.enableScissor(x + 2, 58, x + width - 9, 58 + height);
        if (matches.isEmpty()) {
            graphics.text(font, WorkbenchText.label("No matching biomes"), x + 7, 63, 0xFFB8C4C1, false);
        }

        int hovered = choiceAt(mx, my);
        for (int i = scroll.value() / ROW; i < matches.size(); i++) {
            int y = 58 + i * ROW - scroll.value();
            if (y >= 58 + height) {
                break;
            }

            String id = matches.get(i);
            boolean active = selected.equals(id);
            if (hovered == i || active) {
                graphics.fill(x + 3, y, x + width - 9, y + ROW, active ? 0xFF354833 : 0xFF303938);
            }

            var label = WorkbenchText.label(WorkbenchScreen.name(id));
            graphics.text(font, WorkbenchText.fit(font, label, width - 19), x + 7, y + 5,
                active ? 0xFFB5D988 : 0xFFEEF2ED, false);
        }

        graphics.disableScissor();
        if (height < matches.size() * ROW) {
            scroll.render(graphics, mx, my);
        }
    }
}
