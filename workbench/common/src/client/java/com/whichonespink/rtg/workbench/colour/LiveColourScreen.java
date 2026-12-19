package com.whichonespink.rtg.workbench.colour;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.GrassVariation;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchSlider;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Displays translucent, non-pausing controls for live biome colour editing.
 *
 * <p>The panel owns tabs, colour controls and biome selection UI. LiveColourSession owns the
 * preview and saving. Escape hides the controls while keeping the preview active, whereas Cancel
 * restores the session's original colours.</p>
 */
final class LiveColourScreen extends Screen implements WorkbenchPanel {

    private static final String[] TAB_NAMES = {"Grass", "Water", "Foliage", "Noise"};
    private final LiveColourSession session;
    private boolean choosing;
    private int tab = 0, panelHeight, scroll;
    private double opacity = .62;
    private String filter = "";
    private static final int WHEEL_RADIUS = 48;
    private static final String[] CONTROL_NAMES = {"Wheel", "HSL", "RGB"};
    private int controlMode;
    private boolean updatingHex, draggingWheel;
    private int wheelRow;
    private double wheelHue, wheelSaturation, wheelBrightness;
    private EditBox wheelHex;
    private String hexError = "";
    private BrightnessSlider brightnessSlider;
    private double[] hsl = {0, 0, 0};
    private int hslRgb = -1;
    private final List<HslSlider> hslSliders = new ArrayList<>();
    private final List<RgbSlider> rgbSliders = new ArrayList<>();
    private final List<AbstractWidget> rows = new ArrayList<>();
    private final List<Integer> positions = new ArrayList<>();
    private int row;

    LiveColourScreen(LiveColourSession session) {

        super(Component.literal("Live biome colours"));
        this.session = session;
        tab = WorkbenchPreferences.read().colourTab();
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int x, int y, float dt) {

    }

    private void button(String label, int x, int y, int w, Runnable action) {

        addRenderableWidget(new WorkbenchButton(Component.literal(label), b -> {
            if (!session.saving) {
                action.run();
            }
        }, x, y, w, 20));
    }

    private void addTab(int index) {

        Component label = Component.literal(TAB_NAMES[index]);
        if (tab == index) {
            label = Component.literal(TAB_NAMES[index]).withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW);
        }

        Button.OnPress action = new Button.OnPress() {
            @Override
            public void onPress(Button button) {

                selectTab(index);
            }
        };
        addRenderableWidget(new WorkbenchButton(label, action, 16 + index * 64, 34, 60, 20));
    }

    private void selectTab(int index) {

        if (session.saving || tab == index) {
            return;
        }

        tab = index;
        scroll = 0;
        try {
            WorkbenchPreferences.saveColourTab(tab);
        }
        catch (IOException e) {
            Rtg.LOGGER.warn("Could not save colour overlay tab", e);
        }

        rebuildWidgets();
    }

    private void rowButton(String label, Runnable action) {

        var b = new WorkbenchButton(Component.literal(label), v -> {
            if (!session.saving) {
                action.run();
            }
        }, 16, row, 252, 20);
        addRow(b);
    }

    private void addRow(AbstractWidget w) {

        addRenderableWidget(w);
        rows.add(w);
        positions.add(row);
        row += 24;
    }

    private void slider(String label, double value, double min, double max, DoubleConsumer action) {

        var b = new WorkbenchSlider(16, row, 252, 20, Component.empty(), (value - min) / (max - min)) {
            {
                updateMessage();
            }

            @Override
            protected void updateMessage() {

                setMessage(Component.literal(
                    label + ": " + String.format(Locale.ROOT, "%.2f", min + this.value * (max - min))));
            }

            @Override
            protected void applyValue() {

                if (!session.saving) {
                    action.accept(min + this.value * (max - min));
                }
            }
        };
        addRow(b);
    }

    private BiomeColourSettings.Field field() {

        if (tab == 1) {
            return BiomeColourSettings.Field.WATER;
        }

        if (tab == 2) {
            return BiomeColourSettings.Field.FOLIAGE;
        }

        return BiomeColourSettings.Field.GRASS;
    }

    private GrassVariation variation() {

        return session.colours.grassVariation().get(session.selected);
    }

    private void variation(GrassVariation v) {

        session.change(session.colours.grassVariation(session.colours.grassVariation().with(session.selected, v)));
    }

    private int colour() {

        if (tab == 3) {
            return variation().rgb();
        }

        var c = session.colours.resolve(session.selected, field(),
            session.inherited.get(session.selected).waterColor()).rgb();
        if (c != null) {
            return c;
        }

        return session.nativeColour(field());
    }

    private void setColour(int rgb) {

        var hex = String.format(Locale.ROOT, "#%06X", rgb & 0xffffff);
        if (tab == 3) {
            variation(variation().colour(hex));
        }
        else {
            session.change(session.colours.with(session.selected, field(), hex));
        }
    }

    @Override
    protected void init() {

        draggingWheel = false;
        brightnessSlider = null;
        rgbSliders.clear();
        hslSliders.clear();
        syncHsl();
        syncWheel();
        rows.clear();
        positions.clear();
        panelHeight = Math.min(height - 16, 390);
        for (int index = 0; index < TAB_NAMES.length; index++) {
            addTab(index);
        }

        row = 64;
        rowButton(choosing ? "Close biome selector" : "Choose biome (locked while moving)", () -> {
            choosing = !choosing;
            scroll = 0;
            rebuildWidgets();
        });
        if (choosing) {
            var search = new WorkbenchField(font, 16, row, 252, 20, Component.literal("Filter biomes"));
            search.setHint(Component.literal("Filter biomes..."));
            search.setValue(filter);
            search.setResponder(v -> filter = v.toLowerCase(Locale.ROOT));
            addRow(search);
            rowButton("Previous matching biome", () -> select(-1));
            rowButton("Next matching biome", () -> select(1));
            rowButton("Select biome at player", () -> {
                session.selected = session.client.level.getBiome(
                    session.client.player.blockPosition()).unwrapKey().orElseThrow().identifier().toString();
                rebuildWidgets();
            });
        }

        if (tab == 0) {
            String mode;
            if (variation().enabled()) {
                mode = "Mixed";
            }
            else if (session.colours.own(session.selected, field()) == null) {
                mode = "Inherited";
            }
            else {
                mode = "Single";
            }

            rowButton("Grass mode: " + mode + " (cycle)", () -> {
                if (mode.equals("Inherited")) {
                    setColour(colour());
                    variation(variation().enabled(false));
                }
                else if (mode.equals("Single")) {
                    setColour(colour());
                    variation(variation().enabled(true));
                }
                else {
                    session.change(session.colours.with(session.selected, BiomeColourSettings.Field.GRASS, null));
                    variation(variation().enabled(false));
                }

                rebuildWidgets();
            });
        }

        if (tab == 3) {
            rowButton("Mixed grass: " + (variation().enabled() ? "ON" : "OFF"), () -> {
                variation(variation().enabled(!variation().enabled()));
                rebuildWidgets();
            });
        }

        rowButton("Colour controls: " + CONTROL_NAMES[controlMode] + " (switch)", this::switchControls);
        var hex = new WorkbenchField(font, 16, row, 252, 20,
            Component.literal(tab == 3 ? "Secondary tint #RRGGBB" : "Colour #RRGGBB"));
        hex.setMaxLength(32);
        hex.setValue(String.format(Locale.ROOT, "#%06X", colour()));
        hexError = "";
        hex.setResponder(this::editHex);
        addRow(hex);
        wheelHex = hex;
        if (controlMode == 0) {
            wheelRow = row;
            row += WHEEL_RADIUS * 2 + 12;
            brightnessSlider = new BrightnessSlider();
            addRow(brightnessSlider);
        }

        for (int i = 0; controlMode != 0 && i < 3; i++) {
            if (controlMode == 1) {
                var slider = new HslSlider(i, hex);
                hslSliders.add(slider);
                addRow(slider);
            }
            else {
                var slider = new RgbSlider(i, hex);
                rgbSliders.add(slider);
                addRow(slider);
            }
        }

        if (tab == 3) {
            slider("Patch size", variation().scale(), 4, 512, v -> variation(variation().with(1, v)));
            slider("Coverage", variation().balance(), 0, 1, v -> variation(variation().with(2, v)));
            slider("Strength", variation().strength(), 0, 1, v -> variation(variation().with(0, v)));
            slider("Blend softness", variation().softness(), .02, 1,
                v -> variation(variation().shape(v, variation().irregularity(), variation().patternSeed())));
            slider("Edge irregularity", variation().irregularity(), 0, 1,
                v -> variation(variation().shape(variation().softness(), v, variation().patternSeed())));
            rowButton("Pattern seed: " + variation().patternSeed() + " (next)", () -> {
                variation(variation().shape(variation().softness(), variation().irregularity(),
                    variation().patternSeed() + 1));
                rebuildWidgets();
            });
            rowButton("Reset noise settings", () -> {
                variation(GrassVariation.defaults());
                rebuildWidgets();
            });
        }
        else {
            rowButton("Inherit biome / mod defaults", this::inheritColour);
            rowButton("Use native biome colour", this::nativeColour);
            rowButton("Use RTG global colour", this::globalColour);
        }

        slider("Panel opacity", opacity, .15, .95, v -> opacity = v);
        button("Save", 16, panelHeight - 40, 80, this::save);
        button("Cancel", 102, panelHeight - 40, 80, LiveColourOverlay::cancel);
        button("Hide / F8", 188, panelHeight - 40, 80, LiveColourOverlay::hide);
        position();
    }

    static Integer parseHex(String text) {

        String value = text.strip();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }

        if (!value.matches("[0-9a-fA-F]{6}")) {
            return null;
        }

        return Integer.parseInt(value, 16);
    }

    private void editHex(String text) {

        Integer rgb = parseHex(text);
        if (rgb == null) {
            hexError = "Enter six hex digits, e.g. #BFB755";
            return;
        }

        hexError = "";
        if (updatingHex) {
            return;
        }

        setColour(rgb);
        syncHsl();
        syncWheel();
        for (RgbSlider slider : rgbSliders) {
            slider.sync();
        }

        for (HslSlider slider : hslSliders) {
            slider.sync();
        }
    }

    private void save() {

        if (parseHex(wheelHex.getValue()) == null) {
            hexError = "Enter six hex digits before saving";
            setFocused(wheelHex);
            return;
        }

        session.save();
    }

    private void switchControls() {

        controlMode = (controlMode + 1) % CONTROL_NAMES.length;
        draggingWheel = false;
        rebuildWidgets();
    }

    private void syncWheel() {

        double[] converted = HslColour.fromRgb(colour());
        if (converted[1] > 0) {
            wheelHue = converted[0];
        }

        wheelBrightness = converted[2] + converted[1] * Math.min(converted[2], 1 - converted[2]);
        wheelSaturation = 0;
        if (wheelBrightness > 0) {
            wheelSaturation = 2 * (1 - converted[2] / wheelBrightness);
        }

        if (brightnessSlider != null) {
            brightnessSlider.sync();
        }
    }

    private boolean wheelVisible() {

        int y = wheelRow - scroll;
        return controlMode == 0 && y >= 64 && y + WHEEL_RADIUS * 2 + 8 <= panelHeight - 48;
    }

    private int wheelCentreY() {

        return wheelRow - scroll + WHEEL_RADIUS + 4;
    }

    private void pickWheel(double x, double y) {

        double dx = x - 142;
        double dy = y - wheelCentreY();
        wheelHue = Math.atan2(dy, dx) / (Math.PI * 2);
        wheelHue -= Math.floor(wheelHue);
        wheelSaturation = Math.min(1, Math.hypot(dx, dy) / WHEEL_RADIUS);
        applyWheel();
    }

    private void applyWheel() {

        if (session.saving) {
            return;
        }

        int rgb = ColourPickerScreen.rgb(wheelHue, wheelSaturation, wheelBrightness);
        setColour(rgb);
        syncHsl();
        updatingHex = true;
        try {
            wheelHex.setValue(String.format(Locale.ROOT, "#%06X", rgb));
        }
        finally {
            updatingHex = false;
        }
    }

    private void drawWheel(GuiGraphicsExtractor g) {

        if (!wheelVisible()) {
            return;
        }

        int cy = wheelCentreY();
        for (int y = -WHEEL_RADIUS; y < WHEEL_RADIUS; y += 3) {
            for (int x = -WHEEL_RADIUS; x < WHEEL_RADIUS; x += 3) {
                double distance = Math.hypot(x + 1.5, y + 1.5);
                if (distance > WHEEL_RADIUS) {
                    continue;
                }

                int rgb = ColourPickerScreen.rgb(Math.atan2(y + 1.5, x + 1.5) / (Math.PI * 2),
                    distance / WHEEL_RADIUS, wheelBrightness);
                g.fill(142 + x, cy + y, 145 + x, cy + y + 3, 0xff000000 | rgb);
            }
        }

        int px = 142 + (int) Math.round(Math.cos(wheelHue * Math.PI * 2) * wheelSaturation * WHEEL_RADIUS);
        int py = cy + (int) Math.round(Math.sin(wheelHue * Math.PI * 2) * wheelSaturation * WHEEL_RADIUS);
        g.fill(px - 3, py - 3, px + 4, py + 4, 0xff000000);
        g.fill(px - 2, py - 2, px + 3, py + 3, 0xffffffff);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xff000000 | colour());
    }

    private final class BrightnessSlider extends WorkbenchSlider {

        BrightnessSlider() {

            super(16, row, 252, 20, Component.empty(), wheelBrightness);
            updateMessage();
        }

        void sync() {

            value = wheelBrightness;
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.literal("Brightness: " + Math.round(value * 100) + "%"));
        }

        @Override
        protected void applyValue() {

            if (session.saving) {
                return;
            }

            wheelBrightness = value;
            applyWheel();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {

        if (!session.saving && wheelVisible() && e.button() == 0
            && Math.hypot(e.x() - 142, e.y() - wheelCentreY()) <= WHEEL_RADIUS) {
            draggingWheel = true;
            setFocused(null);
            pickWheel(e.x(), e.y());
            return true;
        }

        return super.mouseClicked(e, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {

        if (draggingWheel && !session.saving && wheelVisible()) {
            pickWheel(e.x(), e.y());
            return true;
        }

        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {

        if (draggingWheel && e.button() == 0) {
            draggingWheel = false;
            return true;
        }

        return super.mouseReleased(e);
    }

    private void inheritColour() {

        colourMode(null);
    }

    private void nativeColour() {

        colourMode(BiomeColourSettings.Mode.NATIVE.name());
    }

    private void globalColour() {

        colourMode(BiomeColourSettings.Mode.GLOBAL.name());
    }

    private void colourMode(String mode) {

        session.change(session.colours.with(session.selected, field(), mode));
        if (tab == 0) {
            variation(variation().enabled(false));
        }

        session.flush();
        rebuildWidgets();
    }

    private String colourSource() {

        if (tab == 3) {
            return "Grass variation / secondary tint";
        }

        return session.colours.resolve(session.selected, field(),
            session.inherited.get(session.selected).waterColor()).source();
    }

    private void syncHsl() {

        int rgb = colour();
        if (rgb == hslRgb) {
            return;
        }

        var converted = HslColour.fromRgb(rgb);

        // Hue is undefined for greys. preserve the user's last hue for subsequent saturation edits.
        if (converted[1] == 0) {
            converted[0] = hsl[0];
        }

        hsl = converted;
        hslRgb = rgb;
    }

    private final class HslSlider extends WorkbenchSlider {

        final int channel;
        final EditBox hex;

        HslSlider(int channel, EditBox hex) {

            super(16, row, 252, 20, Component.empty(), hsl[channel]);
            this.channel = channel;
            this.hex = hex;
            updateMessage();
        }

        void sync() {

            value = hsl[channel];
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.literal(new String[]{"Hue", "Saturation", "Lightness"}[channel] + ": " + Math.round(
                value * (channel == 0 ? 360 : 100)) + (channel == 0 ? "Ãƒâ€šÃ‚Â°" : "%")));
        }

        @Override
        protected void applyValue() {

            if (session.saving) {
                return;
            }

            hsl[channel] = value;
            hslRgb = HslColour.toRgb(hsl[0], hsl[1], hsl[2]);
            setColour(hslRgb);

            // Avoid quantising the other HSL controls through the 8-bit RGB round trip on each drag.
            updatingHex = true;
            try {
                hex.setValue(String.format(Locale.ROOT, "#%06X", hslRgb));
            }
            finally {
                updatingHex = false;
            }
        }
    }

    private final class RgbSlider extends WorkbenchSlider {

        final int channel, shift;
        final EditBox hex;

        RgbSlider(int channel, EditBox hex) {

            super(16, row, 252, 20, Component.empty(), ((colour() >> ((2 - channel) * 8)) & 255) / 255.0);
            this.channel = channel;
            this.shift = (2 - channel) * 8;
            this.hex = hex;
            updateMessage();
        }

        void sync() {

            value = ((colour() >> shift) & 255) / 255.0;
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(
                Component.literal(new String[]{"Red", "Green", "Blue"}[channel] + ": " + Math.round(value * 255)));
        }

        @Override
        protected void applyValue() {

            if (session.saving) {
                return;
            }

            setColour((colour() & ~(255 << shift)) | ((int) Math.round(value * 255) << shift));
            hex.setValue(String.format(Locale.ROOT, "#%06X", colour()));
        }
    }

    private void select(int direction) {

        var list = session.biomes.keySet().stream().filter(s -> s.contains(filter)).toList();
        if (list.isEmpty()) {
            return;
        }

        int i = list.indexOf(session.selected);
        session.selected = list.get(Math.floorMod(i + direction, list.size()));
        rebuildWidgets();
    }

    private void position() {

        int bottom = panelHeight - 48;
        scroll = Math.clamp(scroll, 0, Math.max(0, row - bottom));
        for (int i = 0; i < rows.size(); i++) {
            var w = rows.get(i);
            int y = positions.get(i) - scroll;
            w.setY(y);
            w.visible = y >= 64 && y + 20 <= bottom;
            w.active = w.visible && !session.saving;
        }
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {

        if (x < 280) {
            draggingWheel = false;
            scroll += (int) (-sy * 24);
            position();
            return true;
        }

        return super.mouseScrolled(x, y, sx, sy);
    }

    @Override
    public boolean keyPressed(KeyEvent e) {

        if (LiveColourOverlay.key.matches(e)) {
            LiveColourOverlay.hide();
            return true;
        }

        return super.keyPressed(e);
    }

    @Override
    public void onClose() {

        draggingWheel = false;
        LiveColourOverlay.hide();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {

        g.fill(8, 8, 276, panelHeight + 8, ((int) (opacity * 255) << 24) | 0x18221c);
        g.text(font, WorkbenchText.label("Editing: " + TAB_NAMES[tab]), 16, 13, 0xffeff2e7, false);
        g.fill(250, 12, 268, 22, 0xff000000 | colour());
        String name = session.selected.replace("minecraft:", "");
        g.text(font, WorkbenchText.fit(font, name, 250), 16, 24, 0xffb9d69b, false);
        String status = session.error.isEmpty() ? colourSource() : session.error;
        if (!hexError.isEmpty()) {
            status = hexError;
        }

        g.text(font, WorkbenchText.fit(font, status, 250), 16,
            panelHeight - 13, 0xffeff2e7, false);
        drawWheel(g);
        super.extractRenderState(g, mx, my, dt);
        int selectedX = 16 + tab * 64;
        g.fill(selectedX, 54, selectedX + 60, 57, 0xffffdd55);
    }
}
