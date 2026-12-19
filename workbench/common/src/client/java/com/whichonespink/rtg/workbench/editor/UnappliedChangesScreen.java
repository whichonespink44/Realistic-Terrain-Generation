package com.whichonespink.rtg.workbench.editor;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Keeps closing the editor separate from saving source defaults.
 */
public final class UnappliedChangesScreen extends Screen {

    private final Screen parent;
    private final Runnable apply;
    private final Runnable discard;

    public UnappliedChangesScreen(Screen parent, Runnable apply, Runnable discard) {

        super(Component.literal("Unapplied changes"));
        this.parent = parent;
        this.apply = apply;
        this.discard = discard;
    }

    @Override
    protected void init() {

        int x = width / 2 - 155;
        int y = height / 2;
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Apply"), this::applyClicked, x, y, 100, 20));
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Discard"), this::discardClicked, x + 105, y, 100, 20));
        addRenderableWidget(new WorkbenchButton(Component.literal("Cancel"), this::cancelClicked, x + 210, y, 100, 20));
    }

    private void applyClicked(Button button) {

        apply.run();
    }

    private void discardClicked(Button button) {

        discard.run();
    }

    private void cancelClicked(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        minecraft.gui.setScreen(parent);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, WorkbenchText.label(title.getString()), width / 2, height / 2 - 48, 0xFFB8DB85);
        graphics.centeredText(font, WorkbenchText.label("Apply saves source defaults without reloading this world."),
            width / 2,
            height / 2 - 28, 0xFFFFFFFF);
    }
}
