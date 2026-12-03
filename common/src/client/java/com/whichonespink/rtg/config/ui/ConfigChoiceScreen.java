package com.whichonespink.rtg.config.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminScrollbar;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Shows a searchable choice list anchored to a control in the owning editor.
 *
 * <p>The parent stays visible underneath while this screen handles input. Filtering matches display titles
 * and IDs, and scrolling exposes the remaining matches. Selecting an entry returns to the parent before
 * passing its ID to the callback. Closing or clicking outside the panel leaves the selection unchanged.
 */
final class ConfigChoiceScreen extends AdminScreen implements ConfigPanel {

    record Choice(String id, Component title, Component description) {

    }

    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private final Screen parent;
    private final List<Choice> choices;
    private final String selected;
    private final Consumer<String> accept;
    private final int anchorX;
    private final int anchorY;
    private List<Choice> matches = List.of();
    private String query = "";
    private EditBox search;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int offset;
    private int capacity;

    ConfigChoiceScreen(Screen parent, Component title, List<Choice> choices, String selected,
                       Consumer<String> accept, Button anchor) {

        super(title);
        this.parent = parent;
        this.choices = List.copyOf(choices);
        this.selected = selected;
        this.accept = accept;
        anchorX = anchor.getX();
        anchorY = anchor.getY() + anchor.getHeight();
    }

    @Override
    protected void init() {

        if (parent.width != width || parent.height != height) {
            parent.resize(width, height);
        }

        parent.clearFocus();
        panelWidth = Math.min(360, width - 24);
        left = Math.clamp(anchorX, 12, width - panelWidth - 12);
        int minimumTop = parent instanceof AdminScreen admin ? admin.modalTop() : 38;
        capacity = Math.max(1, Math.min(7, (height - minimumTop - 76) / 24));
        panelHeight = 68 + capacity * 24;
        top = Math.clamp(anchorY, minimumTop, Math.max(minimumTop, height - panelHeight - 8));
        var filtered = new ArrayList<Choice>();
        String needle = query.toLowerCase(Locale.ROOT).strip();
        for (Choice choice : choices) {
            if ((choice.title().getString() + " " + choice.id()).toLowerCase(Locale.ROOT).contains(needle)) {
                filtered.add(choice);
            }
        }

        matches = List.copyOf(filtered);
        offset = Math.clamp(offset, 0, Math.max(0, matches.size() - capacity));
        search = addRenderableWidget(new EditBox(font, left + 8, top + 22, panelWidth - 16, 18,
            Component.translatable("rtg.config.search")));
        search.setHint(Component.translatable("rtg.config.search"));
        search.setValue(query);
        search.setResponder(this::searchChanged);
        for (int index = offset; index < Math.min(offset + capacity, matches.size()); index++) {
            Choice choice = matches.get(index);
            var selection = new Selection(choice.id());
            addRenderableWidget(new AdminButton(choice.title(), selection::select, left + 8,
                top + 46 + (index - offset) * 24, panelWidth - 26, 20, AdminButton.Kind.NAVIGATION)
                .selected(choice.id().equals(selected))).setTooltip(Tooltip.create(choice.description()));
        }

        scrollbar.configure(left + panelWidth - 9, top + 46, capacity * 24 - 4, capacity, matches.size());
        scrollbar.setValue(offset);
        addRenderableWidget(new AdminButton(Component.translatable("rtg.config.colour.cancel"), this::cancel,
            left + panelWidth - 84, top + panelHeight - 22, 76, 18, AdminButton.Kind.ACTION));
    }

    private void searchChanged(String text) {

        int cursor = search.getCursorPosition();
        query = text;
        offset = 0;
        rebuildWidgets();
        search.setCursorPosition(Math.min(cursor, query.length()));
        setFocused(search);
    }

    @Override
    protected void extractCanvas(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(left - 2, top - 2, left + panelWidth + 2, top + panelHeight + 2, AdminTheme.COPPER);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, AdminTheme.ALMOND);
        graphics.text(font, font.plainSubstrByWidth(title.getString(), panelWidth - 16),
            left + 8, top + 7, AdminTheme.COFFEE, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        super.extractRenderState(graphics, x, y, delta);
        scrollbar.render(graphics, x, y);
    }

    private void scrollFromThumb() {

        if (offset != scrollbar.value()) {
            offset = scrollbar.value();
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (scrollbar.mouseDragged(event)) {
            scrollFromThumb();
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        boolean handled = scrollbar.mouseReleased(event);
        return super.mouseReleased(event) || handled;
    }

    private void scroll(int amount) {

        offset = Math.clamp(offset + amount, 0, Math.max(0, matches.size() - capacity));
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if ((event.key() == GLFW.GLFW_KEY_PAGE_UP || event.key() == GLFW.GLFW_KEY_PAGE_DOWN)) {
            scroll(event.key() == GLFW.GLFW_KEY_PAGE_UP ? -capacity : capacity);
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {

        if (vertical != 0) {
            scroll(vertical > 0 ? -1 : 1);
        }

        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (scrollbar.mouseClicked(event)) {
            scrollFromThumb();
            return true;
        }

        if (event.x() < left || event.x() > left + panelWidth || event.y() < top
            || event.y() > top + panelHeight) {
            onClose();
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    private void cancel(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        minecraft.setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {

        return true;
    }

    private final class Selection {

        private final String id;

        private Selection(String id) {

            this.id = id;
        }

        private void select(Button button) {

            minecraft.setScreenAndShow(parent);
            accept.accept(id);
        }
    }
}
