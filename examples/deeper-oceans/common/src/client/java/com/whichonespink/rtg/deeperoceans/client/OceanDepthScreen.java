package com.whichonespink.rtg.deeperoceans.client;

import java.util.function.Consumer;

import com.google.gson.JsonObject;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.rtg.deeperoceans.OceanDepthSettings;

/**
 * Edits a local draft. Done returns it to RTG Settings, while Cancel and Escape leave the parent unchanged.
 */
public final class OceanDepthScreen extends PinkScreen {

    private final Consumer<JsonObject> accepted;
    private int ocean;
    private int shelf;

    public OceanDepthScreen(Screen parent, OceanDepthSettings settings, Consumer<JsonObject> accepted) {

        super(Component.translatable("rtg_deeper_oceans.title"), parent);
        this.accepted = accepted;
        ocean = settings.oceanDepth();
        shelf = settings.shelfDepth();
    }

    @Override
    protected void init() {

        addRenderableWidget(new DepthSlider(true, 60));
        addRenderableWidget(new DepthSlider(false, 90));
        addRenderableWidget(Button.builder(Component.translatable("rtg_deeper_oceans.reset"), this::reset)
            .bounds(width / 2 - 150, 126, 300, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), this::done)
            .bounds(width / 2 - 150, height - 28, 146, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), this::cancel)
            .bounds(width / 2 + 4, height - 28, 146, 20).build());
    }

    private void reset(Button button) {

        ocean = OceanDepthSettings.defaults().oceanDepth();
        shelf = OceanDepthSettings.defaults().shelfDepth();
        rebuildWidgets();
    }

    private void done(Button button) {

        accepted.accept(new OceanDepthSettings(1, ocean, shelf).json());
        onClose();
    }

    private void cancel(Button button) {

        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.centeredText(font, title, width / 2, 18, 0xffffffff);
        graphics.centeredText(font, Component.translatable("rtg_deeper_oceans.scope"), width / 2, 38, 0xffffffff);
    }

    private static Component depthLabel(int adjustment) {

        if (adjustment == 0) {
            return Component.translatable("rtg_deeper_oceans.normal");
        }

        String direction = adjustment > 0 ? "deeper" : "shallower";
        String amount = Math.abs(adjustment) == 1 ? "one" : "many";
        return Component.translatable("rtg_deeper_oceans." + direction + "." + amount, Math.abs(adjustment));
    }

    private final class DepthSlider extends AbstractSliderButton {

        private final boolean oceanControl;
        private final int minimum;
        private final int maximum;

        private DepthSlider(boolean oceanControl, int y) {

            super(OceanDepthScreen.this.width / 2 - 150, y, 300, 20, Component.empty(), 0);
            this.oceanControl = oceanControl;
            minimum = oceanControl ? OceanDepthSettings.OCEAN_MIN : OceanDepthSettings.SHELF_MIN;
            maximum = oceanControl ? OceanDepthSettings.OCEAN_MAX : OceanDepthSettings.SHELF_MAX;
            value = (double) (selected() - minimum) / (maximum - minimum);
            updateMessage();
        }

        private int selected() {

            return oceanControl ? ocean : shelf;
        }

        @Override
        protected void updateMessage() {

            String key = oceanControl ? "rtg_deeper_oceans.ocean" : "rtg_deeper_oceans.shelf";
            setMessage(Component.translatable(key, depthLabel(selected())));
        }

        @Override
        protected void applyValue() {

            int adjustment = minimum + (int) Math.round(value * (maximum - minimum));
            if (oceanControl) {
                ocean = adjustment;
            }
            else {
                shelf = adjustment;
            }

            updateMessage();
        }
    }
}
