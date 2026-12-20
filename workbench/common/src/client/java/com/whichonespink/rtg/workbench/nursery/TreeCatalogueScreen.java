package com.whichonespink.rtg.workbench.nursery;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.whichonespink.pinklib.client.gui.PinkScreen;
import com.whichonespink.pinklib.client.gui.PinkScrollbar;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.workbench.WorkbenchClient;
import com.whichonespink.rtg.workbench.editor.WorkbenchButton;
import com.whichonespink.rtg.workbench.editor.WorkbenchField;
import com.whichonespink.rtg.workbench.editor.WorkbenchText;
import com.whichonespink.rtg.workbench.ui.SelectorButton;
import com.whichonespink.rtg.workbench.ui.WorkbenchPanel;

/**
 * Shared visual catalogue for browsing and recipe selection.
 */
public final class TreeCatalogueScreen extends PinkScreen implements WorkbenchPanel {

    private final Predicate<TreeBrushSettings.Variant> selection;
    private final Runnable cancel;
    private final TreeBrushSettings.Variant selected;
    private final PinkScrollbar scroll = new PinkScrollbar(PinkScrollbar.Orientation.VERTICAL);
    private final List<Card> cards = new ArrayList<>();
    private String query = "";
    private int left, cardWidth, cardHeight, bottom;
    private boolean accepted;
    private boolean savedPresets, filterOpen;
    private String libraryError = "";
    private SelectorButton filterButton;
    private Button catalogueOption, presetsOption;
    private static final int TOP = 86;

    private record Item(String name, String subtitle, TreeBrushSettings.Variant variant, long seed,
                        TreePresetLibrary.Preset preset, String error) {

        TreeThumbnailCache.Key key() {

            return new TreeThumbnailCache.Key(variant, seed);
        }

        String label() {

            return preset == null && variant != null ? TreeNames.label(variant.generator()) : name;
        }
    }

    private final class CardButton extends Button {

        private CardButton(Item entry, int x, int y) {

            super(x, y, cardWidth, cardHeight, Component.literal(entry.label()),
                TreeCatalogueScreen.this::choose, DEFAULT_NARRATION);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

            return event.y() >= TOP && event.y() < bottom && super.mouseClicked(event, twice);
        }

        @Override
        public boolean isMouseOver(double x, double y) {

            return y >= TOP && y < bottom && super.isMouseOver(x, y);
        }

        @Override
        public void extractContents(GuiGraphicsExtractor graphics, int x, int y, float delta) {

            // The catalogue draws the image and both names together.
        }
    }

    private record Card(Item entry, Button button, Button inspect, int row) {

    }

    public TreeCatalogueScreen(Screen parent) {

        this(parent, null, null, null);
    }

    public TreeCatalogueScreen(Screen parent, TreeBrushSettings.Variant selected,
                               Predicate<TreeBrushSettings.Variant> selection, Runnable cancel) {

        super(Component.literal("Tree Nursery"), parent);
        this.selected = selected;
        this.selection = selection;
        this.cancel = cancel;
    }

    @Override
    protected void init() {

        cards.clear();
        catalogueOption = null;
        presetsOption = null;
        int contentWidth = Math.min(720, width - 32);
        left = (width - contentWidth) / 2;
        cardWidth = (contentWidth - 24) / 3;
        cardHeight = Math.max(80, Math.min(190, height - 140));
        bottom = height - 36;
        EditBox search = new WorkbenchField(font, left, 56, contentWidth - 110, 20, Component.literal("Search trees"));
        search.setHint(Component.literal("Search trees or preset names"));
        search.setValue(query);
        search.setResponder(this::search);
        addRenderableWidget(search);
        addRenderableWidget(
            new WorkbenchButton(Component.literal("Retry previews"), this::retry, left + contentWidth - 104, 56, 104,
                20));
        addRenderableWidget(
            new WorkbenchButton(Component.literal(selection == null ? "Back" : "Cancel"), this::back, width / 2 - 60,
                height - 26, 120, 20));
        populate();
        filterButton = addRenderableWidget(
            new SelectorButton(Component.literal(savedPresets ? "Saved presets" : "Catalogue"),
                left, 30, 160, this::toggleFilter));
        catalogueOption = addRenderableWidget(
            new WorkbenchButton(Component.literal("Catalogue"), this::showCatalogue, left, 50, 160, 20));
        presetsOption = addRenderableWidget(
            new WorkbenchButton(Component.literal("Saved presets"), this::showPresets, left, 70, 160, 20));
        filterOpen = false;
        catalogueOption.visible = false;
        presetsOption.visible = false;
    }

    private void toggleFilter() {

        filterOpen = !filterOpen;
        filterButton.expanded(filterOpen);
        catalogueOption.visible = filterOpen;
        presetsOption.visible = filterOpen;
    }

    private void showCatalogue(Button button) {

        setFilter(false);
    }

    private void showPresets(Button button) {

        setFilter(true);
    }

    public void setFilter(boolean presets) {

        savedPresets = presets;
        scroll.setValue(0);
        rebuildWidgets();
    }

    private List<Item> items() {

        List<Item> result = new ArrayList<>();
        libraryError = "";
        if (!savedPresets) {
            for (TreeCatalogue.Entry entry : TreeCatalogue.entries(query)) {
                result.add(new Item(entry.name(), entry.friendlyName(), variant(entry.tree()),
                    TreeSpecimenCapture.SEED, null, null));
            }

            return result;
        }

        try {
            for (TreePresetLibrary.Entry entry : TreePresetLibrary.forGame(
                minecraft.gameDirectory.toPath()).entries()) {
                var preset = entry.preset();
                String name = preset == null ? entry.filename() : preset.name();
                String subtitle = preset == null ? "Invalid preset" : TreeNames.label(preset.variant().generator());
                if (!(name + " " + subtitle).toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))) {
                    continue;
                }

                result.add(new Item(name, subtitle, preset == null ? null : preset.variant(),
                    preset == null ? 0 : preset.seed(), preset, entry.error()));
            }
        }
        catch (Exception exception) {
            libraryError = exception.getMessage();
        }

        return result;
    }

    private void search(String value) {

        query = value;
        scroll.setValue(0);
        populate();
    }

    private void populate() {

        for (Card card : cards) {
            removeWidget(card.button());
            removeWidget(card.inspect());
        }

        cards.clear();
        List<Item> entries = items();
        for (int i = 0; i < entries.size(); i++) {
            Item entry = entries.get(i);
            int row = i / 3 * (cardHeight + 8);
            Button button = new CardButton(entry, left + i % 3 * (cardWidth + 8), TOP + row);
            button.setTooltip(Tooltip.create(Component.literal(entry.label())));
            button.active = entry.error() == null;
            addRenderableWidget(button);
            Button inspect = new WorkbenchButton(Component.literal("Inspect"), this::inspect, button.getX() + 5, 0,
                cardWidth - 10, 18);
            inspect.active = entry.error() == null;
            addRenderableWidget(inspect);
            cards.add(new Card(entry, button, inspect, row));
        }

        int viewport = Math.max(1, bottom - TOP);
        scroll.configure(left + 3 * (cardWidth + 8) - 8, TOP, viewport, viewport,
            (entries.size() + 2) / 3 * (cardHeight + 8));
        position();
        if (catalogueOption != null) {
            removeWidget(catalogueOption);
            removeWidget(presetsOption);
            addRenderableWidget(catalogueOption);
            addRenderableWidget(presetsOption);
        }
    }

    private void position() {

        for (Card card : cards) {
            Button button = card.button();
            button.setY(TOP + card.row() - scroll.value());
            button.visible = button.getBottom() > TOP && button.getY() < bottom;
            card.inspect().setY(button.getBottom() - 23);
            card.inspect().visible = card.inspect().getY() >= TOP && card.inspect().getBottom() <= bottom;
            if (!button.visible && button.isFocused()) {
                setFocused(null);
            }
        }
    }

    private void choose(Button button) {

        if (selection == null) {
            inspect(button);
            return;
        }

        for (Card card : cards) {
            if (card.button() == button && card.entry().error() == null && selection.test(card.entry().variant())) {
                accepted = true;
                onClose();
                return;
            }
        }
    }

    private TreeBrushSettings.Variant variant(TreeType tree) {

        if (selected != null && selected.generator() == tree) {
            return selected;
        }

        return TreeBrushSettings.Variant.defaults(tree);
    }

    private void inspect(Button button) {

        for (Card card : cards) {
            if ((card.inspect() == button || card.button() == button) && card.entry().error() == null) {
                Predicate<TreeBrushSettings.Variant> use = selection == null ? null : this::acceptDetails;
                minecraft.gui.setScreen(new TreeDetailScreen(this, card.entry().variant(), use, card.entry().preset(),
                    card.entry().seed()));
                return;
            }
        }
    }

    private boolean acceptDetails(TreeBrushSettings.Variant value) {

        accepted = selection.test(value);
        return accepted;
    }

    private void retry(Button button) {

        TreeThumbnailCache.retry();
    }

    private void back(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        if (!accepted && cancel != null) {
            cancel.run();
        }

        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void tick() {

        super.tick();
        if (accepted) {
            onClose();
            return;
        }

        List<TreeThumbnailCache.Key> visible = new ArrayList<>();
        for (Card card : cards) {
            if (card.button().visible && card.entry().error() == null) {
                visible.add(card.entry().key());
            }
        }

        TreeThumbnailCache.tickKeys(minecraft, visible);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {

        if (y >= TOP && y < bottom) {
            scroll.scrollBy((int) (-sy * 28));
            position();
            return true;
        }

        return super.mouseScrolled(x, y, sx, sy);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {

        if (filterOpen) {
            if (catalogueOption.mouseClicked(event, twice) || presetsOption.mouseClicked(event, twice)) {
                return true;
            }

            toggleFilter();
            return true;
        }

        if (scroll.mouseClicked(event)) {
            position();
            return true;
        }

        for (Card card : cards) {
            if (card.inspect().visible && card.inspect().mouseClicked(event, twice)) {
                return true;
            }
        }

        return super.mouseClicked(event, twice);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double x, double y) {

        if (scroll.mouseDragged(event)) {
            position();
            return true;
        }

        return super.mouseDragged(event, x, y);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {

        return scroll.mouseReleased(event) || super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {

        if (!(getFocused() instanceof EditBox) && WorkbenchClient.PANEL_KEY.matches(event)) {
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {

        g.fill(0, 0, width, height, 0xFF141818);
        g.centeredText(font, WorkbenchText.label("Tree Nursery"), width / 2, 12, 0xFFB8DB85);
        g.enableScissor(left, TOP, width - left, bottom);
        for (Card card : cards) {
            Button button = card.button();
            if (!button.visible) {
                continue;
            }

            int x = button.getX();
            int y = button.getY();
            int colour = selected != null && selected.equals(card.entry().variant()) ? 0xFFACC788 : 0xFF697263;
            if (button.isFocused() || button.isHovered()) {
                colour = 0xFFDEE9D1;
            }

            g.fill(x, y, x + cardWidth, y + cardHeight, colour);
            g.fill(x + 1, y + 1, x + cardWidth - 1, y + cardHeight - 1, 0xFF273027);
            int side = Math.min(cardWidth - 8, cardHeight - 67);
            var texture = card.entry().error() == null ? TreeThumbnailCache.image(card.entry().key()) : null;
            if (texture != null) {
                int tx = x + (cardWidth - side) / 2;
                g.blit(texture, tx, y + 3, tx + side, y + 3 + side, 0, 1, 0, 1);
            }
            else {
                g.text(font, WorkbenchText.label(card.entry().error() == null ? "Preview pending" : "Unavailable"),
                    x + 5, y + side / 2,
                    0xFFA9B49E, false);
            }

            int textY = y + cardHeight - 60;
            for (var line : font.split(WorkbenchText.label(card.entry().name()), cardWidth - 10)) {
                g.text(font, line, x + 5, textY, 0xFFFFFFFF, false);
                textY += 10;
                if (textY >= y + cardHeight - 40) {
                    break;
                }
            }

            g.text(font, WorkbenchText.fit(font, card.entry().subtitle(), cardWidth - 10),
                x + 5, y + cardHeight - 37, 0xFFBBC6C3, false);
            if (mx >= x && mx < x + cardWidth && my >= y && my < y + cardHeight) {
                String detail = card.entry().error();
                if (detail == null) {
                    detail = texture == null ? TreeThumbnailCache.status(card.entry().key()) : "";
                }

                button.setTooltip(Tooltip.create(Component.literal(card.entry().label() + "\n" + detail)));
            }
        }

        g.disableScissor();
        if (cards.isEmpty()) {
            String message = libraryError;
            if (message.isEmpty()) {
                message = savedPresets ? "No saved presets. Inspect a tree to save one." : "No matching trees.";
            }
            g.text(font, WorkbenchText.fit(font, message, width - 2 * left), left, TOP + 10, 0xFFBBC6C3, false);
        }

        scroll.render(g, mx, my);
        super.extractRenderState(g, mx, my, delta);
    }
}
