package com.whichonespink.rtg.config.ui;

import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.ConfigSettings;

import com.whichonespink.rtg.config.edit.ConfigEditingSession;

import java.util.List;

import com.google.gson.JsonElement;
import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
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
 * Shows a snapshot of pending changes before the shared configuration session is saved.
 *
 * <p>Rows translate known settings and display inverted booleans as the player sees them. Missing colour
 * values are shown as inherited. Long values can be opened in the details view without editing the draft.
 *
 * <p>The snapshot is captured when this screen opens. Save delegates to the owning ConfigScreen, which
 * handles validation, file conflicts and refresh failures. Closing returns to the originating editor.
 */
final class ConfigReviewScreen extends AdminScreen implements ConfigPanel {

    private final AdminScrollbar scrollbar = new AdminScrollbar();
    private final Screen parent;
    private final ConfigScreen owner;
    private final List<ConfigEditingSession.Change> changes;
    private int offset;
    private int capacity;
    private int left;
    private int panelWidth;
    private int top;

    ConfigReviewScreen(Screen parent, ConfigScreen owner, ConfigEditingSession session) {

        super(Component.translatable("rtg.config.review_title"));
        this.parent = parent;
        this.owner = owner;
        changes = session.changes();
    }

    @Override
    protected void init() {

        if (parent.width != width || parent.height != height) {
            parent.resize(width, height);
        }

        parent.clearFocus();
        panelWidth = Math.min(620, width - 24);
        left = (width - panelWidth) / 2;
        top = parent instanceof AdminScreen admin ? admin.modalTop() : 90;
        capacity = Math.max(1, (height - top - 90) / 38);
        offset = Math.clamp(offset, 0, Math.max(0, changes.size() - capacity));
        for (int index = offset; index < Math.min(changes.size(), offset + capacity); index++) {
            var change = changes.get(index);
            String text = name(change) + " / " + values(change);
            var row = new AdminButton(Component.literal(text), this::details, left + 10,
                top + 28 + (index - offset) * 38, panelWidth - 30, 30, AdminButton.Kind.LINK);
            row.setTooltip(Tooltip.create(Component.literal(text)));
            addRenderableWidget(row);
        }

        scrollbar.configure(left + panelWidth - 9, top + 28, capacity * 38 - 4, capacity, changes.size());
        scrollbar.setValue(offset);
        int half = (panelWidth - 24) / 2;
        addRenderableWidget(new AdminButton(Component.translatable("rtg.config.keep"), this::cancel,
            left + 10, height - 34, half, 22, AdminButton.Kind.ACTION));
        addRenderableWidget(new AdminButton(Component.translatable("rtg.config.save"), this::save,
            left + 14 + half, height - 34, half, 22, AdminButton.Kind.PRIMARY));
    }

    private static String name(ConfigEditingSession.Change change) {

        String id = change.file() + "." + String.join(".", change.path());
        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.id().equals(id)) {
                return Component.translatable(setting.translation()).getString();
            }
        }

        if (change.path().getFirst().equals("regional_decoration")) {
            return Component.translatable("rtg.regional.title").getString() + " / " + change.path().getLast();
        }

        if (change.file().equals("biome-colours")) {
            return String.join(" / ", change.path());
        }

        return Component.translatable("rtg.config.biomes").getString() + " / " + change.path().getLast();
    }

    private static String values(ConfigEditingSession.Change change) {

        boolean inverted = false;
        for (ConfigSetting setting : ConfigSettings.ALL) {
            if (setting.file().equals(change.file()) && setting.path().equals(change.path())) {
                inverted = setting.inverted();
                break;
            }
        }

        return value(change.before(), inverted) + " -> " + value(change.after(), inverted);
    }

    private static String value(JsonElement value, boolean inverted) {

        if (value == null) {
            return Component.translatable("rtg.config.colour.mode_INHERIT").getString();
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            boolean enabled = value.getAsBoolean() != inverted;
            return Component.translatable(enabled ? "rtg.config.on" : "rtg.config.off").getString();
        }

        if (value.isJsonPrimitive()) {
            return value.getAsString();
        }

        return value.toString();
    }

    @Override
    protected void extractCanvas(GuiGraphicsExtractor graphics, int x, int y, float delta) {

        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(0, top - 4, width, height, 0x88000000);
        graphics.fill(left, top, left + panelWidth, height - 6, AdminTheme.ALMOND);
        graphics.text(font, title, left + 10, top + 8, AdminTheme.COFFEE, false);
        Component help = Component.translatable("rtg.config.review_help");
        graphics.text(font, font.plainSubstrByWidth(help.getString(), panelWidth - 20),
            left + 10, height - 56, AdminTheme.COFFEE, false);
    }

    private void details(Button button) {

        minecraft.setScreenAndShow(new ConfigDetailsScreen(this, button.getMessage()));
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

        offset = Math.clamp(offset + amount, 0, Math.max(0, changes.size() - capacity));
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

        return super.mouseClicked(event, twice);
    }

    private void save(Button button) {

        owner.commit(parent);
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
}
