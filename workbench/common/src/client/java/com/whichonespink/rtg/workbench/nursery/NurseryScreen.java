package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.pinklib.client.gui.PinkScrollbar;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchSlider;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.SelectorButton;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;
import com.whichonespink.rtg.workbench.world.WorldRegeneration;

/**
 * Edits tree nursery settings and provides navigation between generated specimens.
 *
 * <p>The screen holds a local draft with tree, palette and species controls. NurseryStore saves
 * that draft separately from the settings applied to the nursery world. Regeneration and specimen
 * viewing are explicit actions rather than effects of moving a slider.</p>
 */
public final class NurseryScreen extends PinkScreen implements WorkbenchPanel {

    private NurserySettings draft;
    private long seed;
    private String error = "";
    private boolean picker, palettePicker, sliderChanged;
    private int selected;
    private int left, top, w, bodyTop, bottom, y;
    private final PinkScrollbar scroll = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);

    private record Placed(AbstractWidget widget, int row) {

    }

    private record Text(String value, int row) {

    }

    private final List<Placed> controls = new ArrayList<>();
    private final List<Text> labels = new ArrayList<>();

    public NurseryScreen() {

        super(Component.literal("RTG Tree Nursery"), null);
    }

    public NurserySettings draft() {

        return draft;
    }

    private void edit(NurserySettings value) {

        draft = value;
    }

    private boolean save() {

        try {
            NurseryStore.save(seed, draft);
            error = "";
            return true;
        }
        catch (Exception e) {
            error = e.getMessage();
            return false;
        }
    }

    @Override
    protected void init() {

        if (draft == null) {
            try {
                var server = minecraft.getSingleplayerServer();
                if (server == null || !TreeNursery.isWorld(server.overworld())) {
                    throw new IllegalStateException("Open an RTG Tree Nursery world");
                }

                seed = server.overworld().getSeed();
                draft = NurseryStore.read(seed);
                if (TreeNursery.current != null) {
                    selected = Math.clamp((int) Math.round(
                        (minecraft.player.getX() - 8) / TreeNursery.current.settings().effectiveSpacing()), 0, 19);
                }
            }
            catch (Exception e) {
                error = e.getMessage();
                draft = NurserySettings.defaults();
            }
        }

        controls.clear();
        labels.clear();
        w = Math.min(640, width - 12);
        left = width - w - 6;
        top = 6;
        bodyTop = top + 52;
        bottom = height - 76;
        y = 0;
        var selector = new SelectorButton(Component.literal(TreeNames.label(draft.tree())), left + 8,
            top + 24, w - 16, this::toggleTreePicker);
        selector.expanded(picker);
        addRenderableWidget(selector);
        if (picker) {
            for (var tree : TreeType.values()) {
                row(TreeNames.label(tree), () -> {
                    edit(NurserySettings.forTree(tree, draft.sampleSeed(), draft.spacing()));
                    picker = false;
                    scroll.setValue(0);
                    rebuildWidgets();
                });
            }
        }
        else if (palettePicker) {
            row("Back to tree settings", () -> {
                palettePicker = false;
                scroll.setValue(0);
                rebuildWidgets();
            });
            for (var palette : TreePalette.forTree(draft.tree())) {
                row(palette.label(), () -> {
                    edit(new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), draft.trunkShare(),
                        draft.spacing(), draft.sampleSeed(), palette.id(), draft.leavesEnabled(), draft.slender()));
                    palettePicker = false;
                    scroll.setValue(0);
                    rebuildWidgets();
                });
            }
        }
        else {
            text("20 fixed-seed specimens. Blue ground tile = generated; red = failed.");
            text("Choose a design, adjust settings, then Apply & Reopen.");
            if (draft.tree().mushroom()) {
                text("Mushroom height is stem height; the cap sits one block above it.");
            }

            if (draft.tree().ceiba()) {
                text(
                    "Ceiba height = branch-start elevation; crowns extend above it. Trunk proportion controls root spread.");
            }

            if (draft.tree() == TreeType.COCOS_NUCIFERA) {
                text("Palm height = curved trunk path length; fronds retain their original fixed size.");
            }

            if (draft.tree() != TreeType.SALIX_MYRTILLOIDES && !draft.tree().nativeFeature()) {
                number("Minimum height", draft.minHeight(), draft.tree().mushroom() ? 3 : 7,
                    draft.tree().mushroom() ? 16 : 48, v -> edit(
                        new NurserySettings(draft.tree(), (int) v, Math.max((int) v, draft.maxHeight()),
                            draft.trunkShare(), draft.spacing(), draft.sampleSeed(), draft.palette(),
                            draft.leavesEnabled(), draft.slender())), false);
                number("Maximum height", draft.maxHeight(), draft.tree().mushroom() ? 3 : 7,
                    draft.tree().mushroom() ? 16 : 48, v -> edit(
                        new NurserySettings(draft.tree(), Math.min((int) v, draft.minHeight()), (int) v,
                            draft.trunkShare(), draft.spacing(), draft.sampleSeed(), draft.palette(),
                            draft.leavesEnabled(), draft.slender())), false);
                if (!draft.tree().mushroom()) {
                    number("Clear trunk proportion", draft.trunkShare(), .2, draft.tree().maxTrunkShare(), v -> edit(
                        new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), v, draft.spacing(),
                            draft.sampleSeed(), draft.palette(), draft.leavesEnabled(), draft.slender())), true);
                }
            }
            else if (draft.tree() == TreeType.SALIX_MYRTILLOIDES) {
                text(
                    "Legacy fixed-size willow: 13-block trunk, six branches and hanging foliage. Water supplied automatically.");
            }

            if (draft.tree() == TreeType.RHIZOPHORA_MUCRONATA) {
                text("Mangrove height = branch-start elevation; trunk proportion controls spreading roots.");
            }

            if (draft.tree() == TreeType.PINUS_NIGRA) {
                text("Height = full trunk height; crown extends downwards from its top.");
            }

            if (draft.tree() == TreeType.PINUS_MONTICOLA) {
                text("Legacy size input: actual mountain pine height is roughly 2-4 times this value.");
            }

            row((draft.tree().mushroom() ? "Cap: " : "Leaves: ") + (draft.leavesEnabled() ? "Enabled" : "Disabled"),
                () -> {
                    edit(new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), draft.trunkShare(),
                        draft.spacing(), draft.sampleSeed(), draft.palette(), !draft.leavesEnabled(), draft.slender()));
                    rebuildWidgets();
                });
            if (draft.tree().slenderOptions()) {
                number("Foliage amount (1 = original)", draft.slender().foliageAmount(), 0, 2,
                    v -> edit(draft.slender(draft.slender().foliageAmount(v))), true);
                number("Taper length (blocks)", draft.slender().taperLength(), 0, 8,
                    v -> edit(draft.slender(draft.slender().taperLength(v))), false);
                number("Branch frequency (1 = original)", draft.slender().branchFrequency(), 0, 2,
                    v -> edit(draft.slender(draft.slender().branchFrequency(v))), true);
                if (draft.tree() == TreeType.SLENDER_BIRCH_LEANING_LEAFIER) {
                    number("Lean amount (blocks)", draft.slender().leanAmount(), 0, 4,
                        v -> edit(draft.slender(draft.slender().leanAmount(v))), false);
                }
            }

            number("Specimen spacing", draft.spacing(), 32, 128, v -> edit(
                new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), draft.trunkShare(), (int) v,
                    draft.sampleSeed(), draft.palette(), draft.leavesEnabled(), draft.slender())), false);
            text("Effective spacing: " + draft.effectiveSpacing() + " blocks (includes canopy clearance)");
            row("Material palette: " + draft.palette(), () -> {
                palettePicker = true;
                scroll.setValue(0);
                rebuildWidgets();
            });
            text("Sample seed (world seed also contributes)");
            var input = place(
                new WorkbenchField(font, left + 8, bodyTop + y, w - 108, 20, Component.literal("Sample seed")),
                y);
            input.setMaxLength(20);
            input.setValue(Long.toString(draft.sampleSeed()));
            place(new WorkbenchButton(Component.literal("Set seed"), b -> {
                try {
                    long value = Long.parseLong(input.getValue());
                    edit(new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), draft.trunkShare(),
                        draft.spacing(), value, draft.palette(), draft.leavesEnabled(), draft.slender()));
                    error = "";
                    rebuildWidgets();
                }
                catch (NumberFormatException e) {
                    error = "Enter a whole-number seed.";
                }
            }, left + w - 94, bodyTop + y, 78, 20), y);
            y += 26;
            row("New sample set", () -> {
                edit(new NurserySettings(draft.tree(), draft.minHeight(), draft.maxHeight(), draft.trunkShare(),
                    draft.spacing(), draft.sampleSeed() + 1, draft.palette(), draft.leavesEnabled(), draft.slender()));
                rebuildWidgets();
            });
            row("Restore this generator's defaults", () -> {
                edit(NurserySettings.forTree(draft.tree(), draft.sampleSeed(), 48));
                rebuildWidgets();
            });
            var report = TreeNursery.current;
            if (report != null) {
                text("Applied: " + TreeNames.label(report.settings().tree()));
                for (var specimen : report.specimens()) {
                    int slot = specimen.number() - 1;
                    row("#" + specimen.number() + " | height " + specimen.height() + " | " + (specimen.success() ? "Generated" : specimen.reason()),
                        () -> view(slot));
                }
            }
        }

        scroll.configure(left + w - 7, bodyTop, Math.max(20, bottom - bodyTop), Math.max(20, bottom - bodyTop), y);
        position();
        int third = (w - 24) / 3;
        button("Previous", left + 8, height - 62, third, () -> view(Math.floorMod(selected - 1, 20)));
        button("View #" + (selected + 1), left + 12 + third, height - 62, third, () -> view(selected));
        button("Next", left + 16 + third * 2, height - 62, third, () -> view((selected + 1) % 20));
        button("Save & Close", left + 8, height - 32, 110, this::onClose);
        button("Apply & Reopen", left + w - 152, height - 32, 144, () -> {
            if (save() && WorldRegeneration.requestNursery(minecraft, draft) == 0) {
                error = "Apply failed; see chat.";
            }
        });
    }

    private void view(int slot) {

        if (!save()) {
            return;
        }

        selected = slot;
        var server = minecraft.getSingleplayerServer();
        var id = minecraft.player.getUUID();
        super.onClose();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                TreeNursery.view(player, slot);
            }
        });
    }

    private void number(String title, double value, double min, double max, DoubleConsumer consumer,
                        boolean fractional) {

        text(title);
        place(new WorkbenchSlider(left + 8, bodyTop + y, w - 24, 20, Component.empty(),
            (value - min) / (max - min)) {
            {
                updateMessage();
            }

            private double amount() {

                double n = min + this.value * (max - min);
                return fractional ? Math.round(n * 100) / 100.0 : Math.round(n);
            }

            protected void updateMessage() {

                setMessage(Component.literal(
                    fractional ? String.format(Locale.ROOT, "%.2f", amount()) : Integer.toString((int) amount())));
            }

            protected void applyValue() {

                consumer.accept(amount());
                sliderChanged = true;
            }
        }, y);
        y += 26;
    }

    private void text(String value) {

        for (var line : font.split(WorkbenchText.label(value), w - 30)) {
            var s = new StringBuilder();
            line.accept((i, style, c) -> {
                s.appendCodePoint(c);
                return true;
            });
            labels.add(new Text(s.toString(), y));
            y += 12;
        }

        y += 3;
    }

    private void row(String value, Runnable run) {

        place(
            new WorkbenchButton(Component.literal(value), b -> run.run(), left + 8, bodyTop + y, w - 24, 20),
            y);
        y += 24;
    }

    private void toggleTreePicker() {

        picker = !picker;
        palettePicker = false;
        scroll.setValue(0);
        rebuildWidgets();
    }

    private void button(String value, int x, int yy, int ww, Runnable run) {

        addRenderableWidget(new WorkbenchButton(Component.literal(value), b -> run.run(), x, yy, ww, 20));
    }

    private <T extends AbstractWidget> T place(T widget, int yy) {

        controls.add(new Placed(widget, yy));
        return addRenderableWidget(widget);
    }

    private void position() {

        for (var p : controls) {
            p.widget.setY(bodyTop + p.row - scroll.value());
            p.widget.visible = p.widget.getY() >= bodyTop && p.widget.getBottom() <= bottom;
            if (!p.widget.visible && p.widget.isFocused()) {
                setFocused(null);
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {

        if (mx >= left && my >= bodyTop && my < bottom) {
            scroll.scrollBy((int) (-sy * 28));
            position();
            return true;
        }

        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {

        if (scroll.mouseClicked(e)) {
            position();
            return true;
        }

        return super.mouseClicked(e, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {

        if (scroll.mouseDragged(e)) {
            position();
            return true;
        }

        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {

        boolean handled = scroll.mouseReleased(e) || super.mouseReleased(e);
        if (sliderChanged) {
            sliderChanged = false;
            rebuildWidgets();
        }

        return handled;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {

        if (!(getFocused() instanceof EditBox) && WorkbenchClient.PANEL_KEY.matches(e)) {
            onClose();
            return true;
        }

        return super.keyPressed(e);
    }

    @Override
    public void onClose() {

        if (save()) {
            super.onClose();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {

        g.fill(left, top, left + w, height - 6, 0xFF141818);
        g.outline(left, top, w, height - 12, 0xFF535F4E);
        WorkbenchText.heading(g, font, "RTG Tree Nursery", left + 8, top + 8, w - 16, 0xFFB8DB85);
        g.enableScissor(left + 7, bodyTop, left + w - 8, bottom);
        for (var text : labels) {
            g.text(font, WorkbenchText.label(text.value), left + 8, bodyTop + text.row - scroll.value(), 0xFFBBC6C3,
                false);
        }

        g.disableScissor();
        scroll.render(g, mx, my);
        String state = error;
        if (error.isEmpty()) {
            if (TreeNursery.current != null && draft.equals(TreeNursery.current.settings())) {
                state = "Applied";
            }
            else {
                state = "Draft / apply to regenerate all 20 specimens";
            }
        }

        g.text(font, WorkbenchText.fit(font, state, w - 16), left + 8, height - 74, 0xFFBBC6C3, false);
        super.extractRenderState(g, mx, my, dt);
    }
}
