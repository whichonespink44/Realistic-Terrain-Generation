package com.whichonespink.rtg.workbench.editor;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import com.whichonespink.rtg.workbench.editor.surface.SurfaceEditorView.MixItem;

public class WorkbenchButton extends Button {

    private static final int NAV = 0xFF1A1F1F, LINE = 0xFF404947, TEXT = 0xFFEEF2ED, ACCENT = 0xFFB5D988;

    boolean alignLeft;
    boolean navigation;
    // Null is a plain button. An empty stack still reserves the material column.
    private ItemStack icon;

    void blockIcon(Identifier id) {

        var block = BuiltInRegistries.BLOCK.getValue(id);
        icon = block.asItem().getDefaultInstance();
        if (!icon.isEmpty()) {
            return;
        }

        if (block == Blocks.ATTACHED_MELON_STEM) {
            icon = Items.MELON_SEEDS.getDefaultInstance();
        }
        else if (block == Blocks.ATTACHED_PUMPKIN_STEM) {
            icon = Items.PUMPKIN_SEEDS.getDefaultInstance();
        }
    }

    void material(MixItem item) {

        blockIcon(Identifier.parse(item.block()));
        setTooltip(Tooltip.create(WorkbenchText.label(item.label() + " / " + item.block())));
    }

    BooleanSupplier selected = this::unselected;

    private boolean unselected() {

        return false;
    }

    WorkbenchButton(String label, int x, int y, int width, Runnable action) {

        this(WorkbenchText.label(label), new RunAction(action), x, y, width, 20);
    }

    public WorkbenchButton(Component label, OnPress action, int x, int y, int width, int height) {

        super(x, y, width, height, label, action, DEFAULT_NARRATION);
    }

    private record RunAction(Runnable action) implements OnPress {

        @Override
        public void onPress(Button button) {

            action.run();
        }
    }

    @Override
    public void extractContents(GuiGraphicsExtractor g, int mx, int my, float dt) {

        boolean chosen = selected.getAsBoolean();
        String label = getMessage().getString();
        int bg;
        if (chosen) {
            bg = 0xFF354833;
        }
        else if (active && (label.equals("Apply") || label.equals("Apply & Reload"))) {
            bg = isHoveredOrFocused() ? 0xFF54714B : 0xFF405938;
        }
        else if (isHoveredOrFocused()) {
            bg = 0xFF38413E;
        }
        else {
            bg = navigation ? NAV : 0xFF2A3130;
        }

        g.fill(getX(), getY(), getRight(), getBottom(), active ? bg : NAV);
        if (!navigation || isFocused()) {
            g.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? ACCENT : LINE);
        }

        var font = Minecraft.getInstance().font;
        var text = WorkbenchText.fit(font, label, getWidth() - (icon == null ? 8 : 30));
        int textX = getX() + (getWidth() - font.width(text)) / 2;
        int colour = active ? TEXT : 0xFF95A39F;
        if (active && (label.startsWith("Delete ") || label.startsWith("Discard")
            || label.startsWith("Remove "))) {
            colour = 0xFFFFA796;
        }

        if (chosen) {
            colour = ACCENT;
            g.fill(getX(), getBottom() - 1, getRight(), getBottom(), ACCENT);
        }

        if (icon != null) {
            if (icon.isEmpty()) {
                g.outline(getX() + 6, getY() + 5, 10, 10, 0xFF95A39F);
            }
            else {
                g.item(icon, getX() + 3, getY() + 2);
            }

            textX = getX() + 24;
        }
        else if (navigation || alignLeft) {
            textX = getX() + 6;
        }

        g.text(font, text, textX, getY() + (getHeight() - 8) / 2, colour, false);
    }
}
