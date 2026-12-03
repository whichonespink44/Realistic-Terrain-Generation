package com.whichonespink.rtg.config.ui;

import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminSlider;
import com.whichonespink.rtg.client.gui.AdminTheme;

/**
 * Edits a temporary colour using a hue and saturation wheel, brightness slider and hex or RGB fields.
 *
 * <p>The parent screen remains visible behind the picker. Only Use colour passes the validated hex value
 * to the caller. Closing or cancelling leaves the shared configuration draft unchanged.
 *
 * <p>Text fields and HSV values are synchronised without recursively handling their own updates. Wheel
 * pixels are cached until brightness or layout changes.
 */
public final class ConfigColourPicker extends AdminScreen implements ConfigPanel {

    private final Screen parent;
    private final Consumer<String> accept;
    private final Integer original;
    private final String[] text = new String[4];
    private final EditBox[] inputs = new EditBox[4];
    private double hue;
    private double saturation;
    private double brightness;
    private int radius;
    private int cx;
    private int cy;
    private int left;
    private int top;
    private int[] wheel;
    private double wheelBrightness = -1;
    private boolean dragging;
    private boolean syncing;
    private Button use;
    private Brightness slider;

    public ConfigColourPicker(Screen parent, Component title, Integer initial, Consumer<String> accept) {

        super(title);
        this.parent = parent;
        this.accept = accept;
        original = initial;
        readRgb(initial == null ? 0xffffff : initial);
        updateText();
    }

    private void readRgb(int value) {

        double red = ((value >> 16) & 255) / 255.0;
        double green = ((value >> 8) & 255) / 255.0;
        double blue = (value & 255) / 255.0;
        double maximum = Math.max(red, Math.max(green, blue));
        double minimum = Math.min(red, Math.min(green, blue));
        double difference = maximum - minimum;
        brightness = maximum;
        saturation = maximum == 0 ? 0 : difference / maximum;
        if (difference == 0) {
            return;
        }

        if (maximum == red) {
            hue = (green - blue) / difference;
        }
        else if (maximum == green) {
            hue = (blue - red) / difference + 2;
        }
        else {
            hue = (red - green) / difference + 4;
        }

        hue /= 6;
        hue -= Math.floor(hue);
    }

    private static int rgb(double hue, double saturation, double brightness) {

        double sector = (hue - Math.floor(hue)) * 6;
        double fraction = sector - Math.floor(sector);
        double low = brightness * (1 - saturation);
        double falling = brightness * (1 - saturation * fraction);
        double rising = brightness * (1 - saturation * (1 - fraction));
        double red;
        double green;
        double blue;
        switch ((int) sector) {
            case 0 -> {
                red = brightness;
                green = rising;
                blue = low;
            }
            case 1 -> {
                red = falling;
                green = brightness;
                blue = low;
            }
            case 2 -> {
                red = low;
                green = brightness;
                blue = rising;
            }
            case 3 -> {
                red = low;
                green = falling;
                blue = brightness;
            }
            case 4 -> {
                red = rising;
                green = low;
                blue = brightness;
            }
            default -> {
                red = brightness;
                green = low;
                blue = falling;
            }
        }

        return ((int) Math.round(red * 255) << 16) | ((int) Math.round(green * 255) << 8)
            | (int) Math.round(blue * 255);
    }

    private int selected() {

        return rgb(hue, saturation, brightness);
    }

    private void updateText() {

        int value = selected();
        text[0] = String.format(Locale.ROOT, "#%06X", value);
        text[1] = Integer.toString((value >> 16) & 255);
        text[2] = Integer.toString((value >> 8) & 255);
        text[3] = Integer.toString(value & 255);
    }

    @Override
    protected void init() {

        if (parent.width != width || parent.height != height) {
            parent.resize(width, height);
        }

        parent.clearFocus();
        left = (width - 300) / 2;
        top = Math.max(parent instanceof AdminScreen admin ? admin.modalTop() : 90, (height - 230) / 2);
        radius = Math.max(25, Math.min(75, (height - top - 86) / 2));
        cx = left + 80;
        cy = top + 26 + radius;
        wheel = null;
        for (int index = 0; index < inputs.length; index++) {
            var field = new Input(index);
            int x = left + 170;
            int y = top + (height < 330 ? 52 : 87);
            int size = 120;
            if (index > 0) {
                x += (index - 1) * 41;
                y += 34;
                size = 38;
            }

            inputs[index] = addRenderableWidget(new EditBox(font, x, y, size, 20,
                label(new String[]{"hex", "red", "green", "blue"}[index])));
            inputs[index].setMaxLength(index == 0 ? 7 : 3);
            inputs[index].setValue(text[index]);
            inputs[index].setResponder(field::changed);
        }

        slider = addRenderableWidget(new Brightness(left + 5, cy + radius + 8, height < 330 ? 150 : 290));
        use = addRenderableWidget(new AdminButton(label("use"), this::use,
            left + 5, cy + radius + 34, 142, 20, AdminButton.Kind.PRIMARY));
        addRenderableWidget(new AdminButton(label("cancel"), this::cancel,
            left + 153, cy + radius + 34, 142, 20, AdminButton.Kind.ACTION));
        validate();
    }

    private boolean valid() {

        if (!text[0].matches("#[0-9a-fA-F]{6}")) {
            return false;
        }

        for (int index = 1; index < text.length; index++) {
            if (!text[index].matches("[0-9]{1,3}") || Integer.parseInt(text[index]) > 255) {
                return false;
            }
        }

        return true;
    }

    private void validate() {

        use.active = valid();
        for (EditBox input : inputs) {
            input.setTextColor(use.active ? AdminTheme.ALMOND : 0xffff7777);
        }
    }

    private void sync() {

        syncing = true;
        updateText();
        for (int index = 0; index < inputs.length; index++) {
            inputs[index].setValue(text[index]);
        }

        syncing = false;
        slider.sync();
        validate();
    }

    private void pick(double x, double y) {

        double dx = x - cx;
        double dy = y - cy;
        hue = Math.atan2(dy, dx) / (Math.PI * 2);
        hue -= Math.floor(hue);
        saturation = Math.min(1, Math.hypot(dx, dy) / radius);
        sync();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (event.button() == 0 && Math.hypot(event.x() - cx, event.y() - cy) <= radius) {
            dragging = true;
            setFocused(null);
            pick(event.x(), event.y());
            return true;
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {

        if (dragging) {
            pick(event.x(), event.y());
            return true;
        }

        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        dragging = false;
        return super.mouseReleased(event);
    }

    private void use(Button button) {

        if (valid()) {
            accept.accept(text[0].toUpperCase(Locale.ROOT));
            onClose();
        }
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

    @Override
    protected void extractCanvas(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        parent.extractRenderState(graphics, -1, -1, delta);
        graphics.nextStratum();
        graphics.fill(0, top - 2, width, height, 0x88000000);
        graphics.fill(left - 5, top - 3, left + 305, Math.min(height, cy + radius + 60), AdminTheme.ALMOND);
        graphics.outline(left - 5, top - 3, 310, Math.min(height - top + 3, cy + radius + 63 - top), AdminTheme.COPPER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        String heading = font.plainSubstrByWidth(title.getString(), 290);
        graphics.text(font, heading, (width - font.width(heading)) / 2, top + 5, AdminTheme.CANVAS, false);
        int diameter = radius * 2;
        if (wheel == null || wheelBrightness != brightness) {
            wheel = new int[diameter * diameter];
            wheelBrightness = brightness;
            for (int y = -radius; y < radius; y += 2) {
                for (int x = -radius; x < radius; x += 2) {
                    double distance = Math.hypot(x + 1, y + 1);
                    if (distance <= radius) {
                        wheel[(y + radius) * diameter + x + radius] = 0xff000000
                            | rgb(Math.atan2(y + 1, x + 1) / (Math.PI * 2), distance / radius, brightness);
                    }
                }
            }
        }

        for (int y = -radius; y < radius; y += 2) {
            for (int x = -radius; x < radius; x += 2) {
                int colour = wheel[(y + radius) * diameter + x + radius];
                if (colour != 0) {
                    graphics.fill(cx + x, cy + y, cx + x + 2, cy + y + 2, colour);
                }
            }
        }

        int px = cx + (int) Math.round(Math.cos(hue * Math.PI * 2) * saturation * radius);
        int py = cy + (int) Math.round(Math.sin(hue * Math.PI * 2) * saturation * radius);
        graphics.outline(px - 3, py - 3, 7, 7, AdminTheme.COFFEE);
        graphics.text(font, label(original == null ? "varies" : "original"), left + 170, top + 28,
            AdminTheme.COFFEE, false);
        if (original != null) {
            graphics.fill(left + 170, top + 40, left + 225, top + (height < 330 ? 46 : 60), 0xff000000 | original);
        }

        graphics.text(font, label("new"), left + 232, top + 28, AdminTheme.COFFEE, false);
        graphics.fill(left + 232, top + 40, left + 290, top + (height < 330 ? 46 : 60), 0xff000000 | selected());
        if (height >= 330) {
            graphics.text(font, label("hex"), left + 170, top + 75, AdminTheme.COFFEE, false);
        }

        graphics.text(font, Component.translatable("rtg.config.colour.rgb"), left + 170,
            top + (height < 330 ? 75 : 110), AdminTheme.COFFEE, false);
        if (!valid() && height >= 330) {
            graphics.text(font, label("invalid"), left + 170, top + 146, 0xffff7777, false);
        }
    }

    private static Component label(String key) {

        return Component.translatable("rtg.config.colour." + key);
    }

    private final class Input {

        private final int index;

        private Input(int index) {

            this.index = index;
        }

        private void changed(String value) {

            if (syncing) {
                return;
            }

            text[index] = value;
            if (valid()) {
                int colour;
                if (index == 0) {
                    colour = Integer.parseInt(value.substring(1), 16);
                }
                else {
                    colour = (Integer.parseInt(text[1]) << 16) | (Integer.parseInt(text[2]) << 8)
                        | Integer.parseInt(text[3]);
                }

                readRgb(colour);
                sync();
            }
            else {
                validate();
            }
        }
    }

    private final class Brightness extends AdminSlider {

        private Brightness(int x, int y, int width) {

            super(x, y, width, 20, Component.empty(), brightness);
            updateMessage();
        }

        private void sync() {

            value = brightness;
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.translatable("rtg.config.colour.brightness", Math.round(value * 100)));
        }

        @Override
        protected void applyValue() {

            brightness = value;
            ConfigColourPicker.this.sync();
        }
    }
}
