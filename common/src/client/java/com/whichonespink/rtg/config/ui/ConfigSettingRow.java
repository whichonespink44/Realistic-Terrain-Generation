package com.whichonespink.rtg.config.ui;

import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.config.ConfigSetting;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminSlider;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Builds and renders one numeric or boolean setting from its configuration metadata.
 *
 * <p>The shared session owns the value, editability and validation. Numeric rows link a slider to an
 * editable text field, preserving incomplete or invalid input for correction. Boolean rows account for
 * settings whose stored meaning is inverted from their displayed On or Off state.
 *
 * <p>The parent supplies widget registration, focus and rebuild callbacks. Recreating a row therefore
 * doesn't replace the draft or save anything.
 */
final class ConfigSettingRow {

    private final ConfigEditingSession session;
    private final Font font;
    private Consumer<AbstractWidget> widgets;
    private Consumer<GuiEventListener> focus;
    private Runnable changed;
    private Consumer<String> rebuild;
    private final ConfigSetting setting;
    private final int y;
    private final int x;
    private final int rowWidth;
    private EditBox number;
    private NumberSlider slider;

    ConfigSettingRow(ConfigEditingSession session, Font font, ConfigSetting setting, int x, int y, int rowWidth) {

        this.session = session;
        this.font = font;
        this.setting = setting;
        this.x = x;
        this.rowWidth = rowWidth;
        this.y = y;
    }

    void create(Consumer<AbstractWidget> widgets, Consumer<GuiEventListener> focus,
                Runnable changed, Consumer<String> rebuild, boolean restoreFocus) {

        this.widgets = widgets;
        this.focus = focus;
        this.changed = changed;
        this.rebuild = rebuild;
        if (!session.editable(setting)) {
            return;
        }

        Component help = Component.translatable(setting.translation() + ".help");
        var tooltip = Tooltip.create(Component.translatable(setting.translation()).append("\n").append(help)
            .append("\n").append(label("scope." + setting.category())).append("\n" + setting.id()));
        if (setting.numeric()) {
            slider = addRenderableWidget(new NumberSlider(this, x, y + 50, rowWidth - 84));
            number = addRenderableWidget(new EditBox(font, x + rowWidth - 76, y + 50, 76, 20,
                Component.translatable(setting.translation())));
            number.setMaxLength(64);
            number.setValue(session.text(setting));
            number.setResponder(this::numberChanged);
            number.setTooltip(tooltip);
            number.active = session.editable(setting);
            if (restoreFocus) {
                focus.accept(number);
            }

            slider.active = session.editable(setting);
            slider.setTooltip(tooltip);
        }
        else {
            Component value = label("invalid_boolean");
            if (session.valid(setting)) {
                boolean stored = setting.defaultValue().getAsBoolean();
                if (session.value(setting) != null) {
                    stored = session.value(setting).getAsBoolean();
                }

                value = label(stored != setting.inverted() ? "on" : "off");
            }

            boolean enabled = session.valid(setting) && value.getString().equals(label("on").getString());
            var toggle = addRenderableWidget(new AdminButton(value, this::toggle, x + rowWidth - 150, y + 8,
                84, 20, AdminButton.Kind.SWITCH).selected(enabled));
            toggle.setTooltip(tooltip);
            toggle.active = session.editable(setting);
            if (restoreFocus) {
                focus.accept(toggle);
            }
        }

        button("reset", this::reset, x + rowWidth - 60, y + (setting.numeric() ? -3 : 8), 60).active =
            session.editable(setting);
    }

    private void numberChanged(String value) {

        session.setNumber(setting, value);
        slider.sync();
        changed.run();
    }

    private void toggle(Button button) {

        boolean shown = false;
        if (session.valid(setting)) {
            var current = session.value(setting);
            boolean stored = setting.defaultValue().getAsBoolean();
            if (current != null) {
                stored = current.getAsBoolean();
            }

            shown = stored != setting.inverted();
        }

        session.setBoolean(setting, !shown);
        rebuild.accept(setting.id());
    }

    private void reset(Button button) {

        session.reset(setting);
        rebuild.accept(setting.id());
    }

    void render(GuiGraphicsExtractor graphics, boolean searching) {

        String name = Component.translatable(setting.translation()).getString();
        if (searching) {
            name = label(setting.category()).getString() + " / " + name;
        }

        int reserved = setting.numeric() ? 65 : 160;
        if (!session.editable(setting)) {
            Component status = label("server_controlled");
            reserved = font.width(status) + 12;
            graphics.text(font, status, x + rowWidth - font.width(status), y, AdminTheme.PANEL_TEXT, false);
        }

        graphics.text(font, font.plainSubstrByWidth(name, Math.max(40, rowWidth - reserved)),
            x, y, AdminTheme.PANEL_TEXT, false);
        Component help = Component.translatable(setting.translation() + ".help");
        if (!session.valid(setting)) {
            if (setting.numeric()) {
                help = Component.translatable("rtg.config.invalid", setting.minimum(), setting.maximum());
            }
            else {
                help = label("invalid_boolean");
            }
        }

        int available = rowWidth;
        if (session.editable(setting) && !setting.numeric()) {
            available -= 160;
        }

        drawWrapped(graphics, help, x, y + 16, Math.max(40, available), 3,
            session.valid(setting) ? AdminTheme.PANEL_TEXT : 0xff8b2424);
    }

    void updateValidation() {

        if (number != null) {
            number.setTextColor(session.valid(setting) ? AdminTheme.ALMOND : 0xffff7777);
            if (!session.valid(setting)) {
                number.setTooltip(Tooltip.create(Component.translatable("rtg.config.invalid",
                    setting.minimum(), setting.maximum())));
            }
        }
    }

    void renderPanel(GuiGraphicsExtractor graphics) {

        int bottom = y - 8 + (setting.numeric() && session.editable(setting) ? 88 : 56);
        graphics.fill(x - 8, y - 8, x + rowWidth + 8, bottom, AdminTheme.PANEL);
        graphics.fill(x - 8, bottom - 1, x + rowWidth + 8, bottom, AdminTheme.COFFEE);
    }

    private <T extends AbstractWidget> T addRenderableWidget(T widget) {

        widgets.accept(widget);
        return widget;
    }

    private Button button(String key, Button.OnPress action, int x, int y, int width) {

        return addRenderableWidget(new AdminButton(label(key), action, x, y, width, 20, AdminButton.Kind.ACTION));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config." + key);
    }

    private void drawWrapped(GuiGraphicsExtractor graphics, Component text, int x, int y, int available,
                             int maximumLines, int colour) {

        var lines = font.split(text, available);
        for (int index = 0; index < Math.min(lines.size(), maximumLines); index++) {
            graphics.text(font, lines.get(index), x, y + index * 10, colour, false);
        }
    }

    private final class NumberSlider extends AdminSlider {

        private final ConfigSettingRow row;

        private NumberSlider(ConfigSettingRow row, int x, int y, int w) {

            super(x, y, w, 20, Component.empty(), 0);
            this.row = row;
            sync();
        }

        private void sync() {

            double current = row.setting.defaultValue().getAsDouble();
            var stored = session.value(row.setting);
            if (row.setting.accepts(stored)) {
                current = stored.getAsDouble();
            }

            value = (current - row.setting.minimum()) / (row.setting.maximum() - row.setting.minimum());
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            if (row != null) {
                setMessage(Component.translatable(row.setting.translation()).append(": " + session.text(row.setting)));
            }
        }

        @Override
        protected void applyValue() {

            double number = row.setting.minimum() + value * (row.setting.maximum() - row.setting.minimum());
            row.number.setValue(String.format(Locale.ROOT, "%.2f", number));
        }
    }
}
