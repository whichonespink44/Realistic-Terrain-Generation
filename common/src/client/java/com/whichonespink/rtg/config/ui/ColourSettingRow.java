package com.whichonespink.rtg.config.ui;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.config.ColourSettings;
import com.whichonespink.rtg.config.edit.ConfigEditingSession;
import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Builds the controls and swatch for one colour or grass-variation setting in the selected scope.
 *
 * <p>Colour choices update the shared draft through ConfigEditingSession. The picker keeps its own
 * temporary value until accepted. Grass inputs retain their typed text across row rebuilds, including
 * invalid values that the session must report before saving.
 *
 * <p>ColourSwatchResolver supplies the displayed colour and inheritance source. A checkerboard means
 * there's no resolved RGB sample, rather than a custom checkerboard colour.
 */
final class ColourSettingRow {

    private final Screen parent;
    private final Minecraft minecraft = Minecraft.getInstance();
    private final Font font = minecraft.font;
    private final ConfigEditingSession session;
    private final Supplier<List<String>> scope;
    private final Map<String, String> inputs;
    private final List<String> biomes;
    private final BooleanSupplier advanced;
    private final int left;
    private final int bodyWidth;
    private Consumer<AbstractWidget> widgets;
    private Runnable changed;
    private Runnable rebuild;
    private final String key;
    private final int y;
    private final boolean grass;
    private String rule;
    private Integer effective;
    private String source;
    private String inheritedSource = "swatch_rtg_default";

    ColourSettingRow(Screen parent, ConfigEditingSession session, Supplier<List<String>> scope,
                     Map<String, String> inputs, List<String> biomes, BooleanSupplier advanced,
                     String key, int y, int left, int bodyWidth) {

        this.parent = parent;
        this.session = session;
        this.scope = scope;
        this.inputs = inputs;
        this.biomes = biomes;
        this.advanced = advanced;
        this.left = left;
        this.bodyWidth = bodyWidth;
        this.key = key;
        this.y = y;
        grass = key.startsWith("grass_variation.");
    }

    private int controlOffset() {

        return parent.height < 360 ? 13 : 17;
    }

    private int sourceOffset() {

        return parent.height < 360 ? 36 : 42;
    }

    void create(Consumer<AbstractWidget> widgets, Runnable changed, Runnable rebuild) {

        this.widgets = widgets;
        this.changed = changed;
        this.rebuild = rebuild;
        JsonObject object = values();
        JsonElement value = object.get(key);
        if (grass) {
            var variation = object.get("grass_variation");
            value = null;
            if (variation != null && variation.isJsonObject()) {
                value = variation.getAsJsonObject().get(key.substring(16));
            }
        }

        rule = "INHERIT";
        if (value != null) {
            if (value.isJsonPrimitive()) {
                rule = value.getAsString();
            }
            else {
                rule = value.toString();
            }
        }

        int available = bodyWidth;
        int resetWidth = 48;
        if (grass) {
            String inputKey = scope.get() + ":" + key;
            var box = addRenderableWidget(new EditBox(font, left, y + controlOffset(), available - resetWidth - 4, 20,
                label("grass_" + key.substring(16))));
            box.setMaxLength(64);
            box.setValue(inputs.getOrDefault(inputKey, rule));
            box.setTooltip(Tooltip.create(label("grass_help_" + key.substring(16))));
            box.setResponder(this::grassChanged);
        }
        else {
            resolve();
            int modeWidth = Math.max(50, (available - resetWidth - 8) / 2);
            String mode = rule.startsWith("#") ? "CUSTOM" : rule.toUpperCase(Locale.ROOT);
            addRenderableWidget(new AdminButton(label("mode_" + mode), this::chooseMode,
                left, y + controlOffset(), modeWidth, 20, AdminButton.Kind.SELECT))
                .setTooltip(Tooltip.create(Component.literal(fieldName(key) + "\n" + source).append("\n")
                    .append(label("inheritance_help")).append("\n" + scope.get() + "." + key)));
            button(Component.literal(rule.startsWith("#") ? rule : label("pick").getString()), this::pick,
                left + 4 + modeWidth, y + controlOffset(), available - modeWidth - resetWidth - 8);
        }

        button(Component.translatable("rtg.config.reset"), this::reset, left + bodyWidth - resetWidth,
            y + controlOffset(), resetWidth);
    }

    private void resolve() {

        var field = BiomeColourSettings.Field.valueOf(key.toUpperCase(Locale.ROOT));
        var swatch = ColourSwatchResolver.resolve(minecraft, scope.get(), biomes, decoded(), field);
        effective = swatch.rgb();
        source = swatch.source();
        inheritedSource = swatch.inheritedSource();
    }

    private void chooseMode(Button button) {

        var modes = new ArrayList<>(List.of("INHERIT", "GLOBAL", "NATIVE", "CUSTOM"));
        if (scope.get().size() == 1) {
            modes.remove("GLOBAL");
        }
        else if (advanced.getAsBoolean() && key.equals("water")) {
            modes.add("STANDARD_WATER");
        }

        var choices = new ArrayList<ConfigChoiceScreen.Choice>();
        for (String mode : modes) {
            choices.add(new ConfigChoiceScreen.Choice(mode, label("mode_" + mode), label("explain_" + mode)));
        }

        String current = rule.startsWith("#") ? "CUSTOM" : rule.toUpperCase(Locale.ROOT);
        minecraft.setScreenAndShow(new ConfigChoiceScreen(parent,
            Component.literal(fieldName(key)), choices, current, this::setMode, button));
    }

    private void setMode(String mode) {

        if (mode.equals("CUSTOM")) {
            pick(null);
            return;
        }

        session.setColour(scope.get(), key, mode);
        rebuild.run();
    }

    private void pick(Button button) {

        Integer initial = effective;
        if (rule.matches("#[0-9a-fA-F]{6}")) {
            initial = Integer.parseInt(rule.substring(1), 16);
        }

        String name = label("global").getString();
        if (scope.get().size() > 1) {
            name = scope.get().getLast();
        }

        minecraft.setScreenAndShow(new ConfigColourPicker(parent,
            Component.literal(name + " / " + fieldName(key)), initial, this::accept));
    }

    private void accept(String colour) {

        session.setColour(scope.get(), key, colour);
    }

    private void grassChanged(String text) {

        inputs.put(scope.get() + ":" + key, text);
        JsonElement value = null;
        if (!text.equalsIgnoreCase("INHERIT") && !text.isBlank()) {
            if (text.equals("true") || text.equals("false")) {
                value = new JsonPrimitive(Boolean.parseBoolean(text));
            }
            else {
                try {
                    value = new JsonPrimitive(new BigDecimal(text));
                }
                catch (NumberFormatException exception) {
                    value = new JsonPrimitive(text);
                }
            }
        }

        session.setGrass(scope.get(), key.substring(16), value);
        changed.run();
    }

    private void reset(Button button) {

        if (grass) {
            session.setGrass(scope.get(), key.substring(16), null);
            inputs.remove(scope.get() + ":" + key);
        }
        else {
            session.setColour(scope.get(), key, "INHERIT");
        }

        rebuild.run();
    }

    private Component swatchTooltip() {

        return ColourSwatchResolver.tooltip(rule, inheritedSource);
    }

    void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {

        String name = grass ? label("grass_" + key.substring(16)).getString() : fieldName(key);
        graphics.text(font, Component.literal(name), left, y + 1, AdminTheme.PANEL_TEXT, false);
        if (!grass) {
            if (effective != null) {
                graphics.fill(left, y + sourceOffset(), left + 10, y + sourceOffset() + 10, 0xff000000 | effective);
            }
            else {
                graphics.fill(left, y + sourceOffset(), left + 10, y + sourceOffset() + 10, AdminTheme.ALMOND);
                graphics.fill(left, y + sourceOffset(), left + 5, y + sourceOffset() + 5, AdminTheme.COFFEE);
                graphics.fill(left + 5, y + sourceOffset() + 5, left + 10, y + sourceOffset() + 10, AdminTheme.COFFEE);
            }

            graphics.outline(left - 1, y + sourceOffset() - 1, 12, 12, AdminTheme.CANVAS);
            if (mouseX >= left - 1 && mouseX < left + 11
                && mouseY >= y + sourceOffset() - 1 && mouseY < y + sourceOffset() + 11) {
                Component tooltip = swatchTooltip();
                if (tooltip != null) {
                    graphics.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
                }
            }
        }
    }

    void renderPanel(GuiGraphicsExtractor graphics, int rowHeight) {

        int bottom = y - 8 + rowHeight - 8;
        graphics.fill(left - 8, y - 8, left + bodyWidth + 8, bottom, AdminTheme.PANEL);
        graphics.fill(left - 8, bottom - 1, left + bodyWidth + 8, bottom, AdminTheme.COFFEE);
    }

    private <T extends AbstractWidget> T addRenderableWidget(T widget) {

        widgets.accept(widget);
        return widget;
    }

    private Button button(Component text, Button.OnPress action, int x, int y, int width) {

        return addRenderableWidget(new AdminButton(text, action, x, y, width, 20, AdminButton.Kind.ACTION));
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config.colour." + key);
    }

    private static String fieldName(String key) {

        return label("field_" + key).getString();
    }

    private JsonObject values() {

        JsonElement value = session.colours();
        for (String key : scope.get()) {
            if (value == null || !value.isJsonObject()) {
                return new JsonObject();
            }

            value = value.getAsJsonObject().get(key);
        }

        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    private ColourOverrides decoded() {

        return ColourSettings.decode(session.colours(), "biome-colours", new ArrayList<>());
    }
}
