package com.whichonespink.rtg.workbench.colour;

import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchSlider;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Edits a local colour using a hue and saturation wheel, brightness slider and hex input.
 *
 * <p>The picker keeps its HSV draft separate from the parent's settings. Only Use colour invokes
 * the supplied callback. Closing or cancelling leaves the parent value unchanged.</p>
 */
public final class ColourPickerScreen extends PinkScreen implements WorkbenchPanel {

    private final Consumer<String> accept;
    private final String original;
    private double hue, saturation, brightness;
    private int left, top, radius, cx, cy;
    private boolean dragging, syncing;
    private EditBox hex;
    private Brightness slider;
    private Button use;

    public ColourPickerScreen(Screen parent, String label, String initial, Consumer<String> accept) {

        super(Component.literal(label + " colour"), parent);
        this.accept = accept;
        original = initial;
        readRgb(initial == null ? "#FFFFFF" : initial);
    }

    public String selectedColour() {

        return String.format(Locale.ROOT, "#%06X", rgb(hue, saturation, brightness));
    }

    private void readRgb(String value) {

        int n = Integer.parseInt(value.substring(1), 16);
        double r = ((n >> 16) & 255) / 255.0, g = ((n >> 8) & 255) / 255.0, b = (n & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        brightness = max;
        saturation = max == 0 ? 0 : delta / max;
        if (delta != 0) {
            if (max == r) {
                hue = ((g - b) / delta) / 6;
            }
            else if (max == g) {
                hue = ((b - r) / delta + 2) / 6;
            }
            else {
                hue = ((r - g) / delta + 4) / 6;
            }

            hue -= Math.floor(hue);
        }
    }

    public static int rgb(double h, double s, double v) {

        double sector = (h - Math.floor(h)) * 6, f = sector - Math.floor(
            sector), p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        double[] c = switch ((int) sector) {
            case 0 -> new double[]{v, t, p};
            case 1 -> new double[]{q, v, p};
            case 2 -> new double[]{p, v, t};
            case 3 -> new double[]{p, q, v};
            case 4 -> new double[]{t, p, v};
            default -> new double[]{v, p, q};
        };
        return ((int) Math.round(c[0] * 255) << 16) | ((int) Math.round(c[1] * 255) << 8) | (int) Math.round(
            c[2] * 255);
    }

    @Override
    protected void init() {

        left = (width - 320) / 2;
        top = Math.max(6, (height - 260) / 2);
        radius = Math.max(35, Math.min(82, (height - 120) / 2));
        cx = left + radius + 12;
        cy = top + 34 + radius;
        int right = left + 194;
        hex = addRenderableWidget(new WorkbenchField(font, right, top + 110, 112, 20, Component.literal("Hex colour")));
        hex.setMaxLength(7);
        hex.setValue(selectedColour());
        slider = addRenderableWidget(new Brightness(left + 12, cy + radius + 12, 294));
        use = addRenderableWidget(new WorkbenchButton(Component.literal("Use colour"), b -> {
            accept.accept(selectedColour());
            onClose();
        }, left + 12, cy + radius + 40, 143, 20));
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Cancel"), b -> onClose(), left + 163, cy + radius + 40, 143,
                20));
        hex.setResponder(value -> {
            if (syncing) {
                return;
            }

            use.active = value.matches("#[0-9a-fA-F]{6}");
            if (use.active) {
                readRgb(value);
                slider.sync();
            }
        });
    }

    private void sync() {

        syncing = true;
        hex.setValue(selectedColour());
        syncing = false;
        use.active = true;
        slider.sync();
    }

    private void pick(double x, double y) {

        double dx = x - cx, dy = y - cy;
        hue = Math.atan2(dy, dx) / (Math.PI * 2);
        hue -= Math.floor(hue);
        saturation = Math.min(1, Math.hypot(dx, dy) / radius);
        sync();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {

        if (e.button() == 0 && Math.hypot(e.x() - cx, e.y() - cy) <= radius) {
            dragging = true;
            setFocused(null);
            pick(e.x(), e.y());
            return true;
        }

        return super.mouseClicked(e, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {

        if (dragging) {
            pick(e.x(), e.y());
            return true;
        }

        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {

        if (dragging) {
            dragging = false;
            return true;
        }

        return super.mouseReleased(e);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {

        g.fill(left, top, left + 320, cy + radius + 68, 0xFF141818);
        WorkbenchText.heading(g, font, title.getString(), left + 12, top + 10, 296, 0xFFB8DB85);

        // Small pixel tiles suit Minecraft's UI and avoid per-frame texture uploads.
        for (int y = -radius; y < radius; y += 2) {
            for (int x = -radius; x < radius; x += 2) {
                double distance = Math.hypot(x + 1, y + 1);
                if (distance > radius) {
                    continue;
                }

                int colour = rgb(Math.atan2(y + 1, x + 1) / (Math.PI * 2), distance / radius, brightness);
                g.fill(cx + x, cy + y, cx + x + 2, cy + y + 2, 0xFF000000 | colour);
            }
        }

        int px = cx + (int) Math.round(Math.cos(hue * Math.PI * 2) * saturation * radius), py = cy + (int) Math.round(
            Math.sin(hue * Math.PI * 2) * saturation * radius);
        g.fill(px - 3, py - 3, px + 4, py + 4, 0xFF000000);
        g.fill(px - 2, py - 2, px + 3, py + 3, 0xFFFFFFFF);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFF000000 | rgb(hue, saturation, brightness));
        int right = left + 194;
        g.text(font, WorkbenchText.label(original == null ? "Original: Inherit" : "Original"), right, top + 34,
            0xFFBBC6C3, false);
        if (original != null) {
            g.fill(right, top + 47, right + 112, top + 64, 0xFF000000 | Integer.parseInt(original.substring(1), 16));
        }

        g.text(font, WorkbenchText.label("New colour"), right, top + 72, 0xFFBBC6C3, false);
        g.fill(right, top + 85, right + 112, top + 102, 0xFF000000 | rgb(hue, saturation, brightness));
        g.text(font, WorkbenchText.label("Hue: around"), right, top + 143, 0xFFBBC6C3, false);
        g.text(font, WorkbenchText.label("Saturation: outward"), right, top + 155, 0xFFBBC6C3, false);
        super.extractRenderState(g, mx, my, dt);
    }

    private final class Brightness extends WorkbenchSlider {

        Brightness(int x, int y, int w) {

            super(x, y, w, 20, Component.empty(), brightness);
            updateMessage();
        }

        void sync() {

            value = brightness;
            updateMessage();
        }

        @Override
        protected void updateMessage() {

            setMessage(Component.literal("Brightness: " + Math.round(value * 100) + "%"));
        }

        @Override
        protected void applyValue() {

            brightness = value;
            ColourPickerScreen.this.sync();
        }
    }
}
