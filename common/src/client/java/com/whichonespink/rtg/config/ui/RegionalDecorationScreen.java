package com.whichonespink.rtg.config.ui;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.whichonespink.rtg.client.gui.AdminButton;
import com.whichonespink.rtg.client.gui.AdminScreen;
import com.whichonespink.rtg.client.gui.AdminTheme;
import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.config.DecorationRegionSettings;

/**
 * Edits distribution only; the parent owns review, persistence and world permissions.
 */
final class RegionalDecorationScreen extends AdminScreen implements ConfigPanel {

    private final Screen parent;
    private final DecorationRegionSettings original;
    private final Consumer<DecorationRegionSettings> accept;
    private DecorationRegionSettings draft;
    private ColourBiomeCatalogue catalogue;
    private String biome = "";
    private String query = "";
    private String sizeText;
    private String blendingText;
    private boolean picking;
    private int page;
    private int pages;
    private Button done;

    RegionalDecorationScreen(Screen parent, DecorationRegionSettings settings,
                             Consumer<DecorationRegionSettings> accept) {

        super(label("title"));
        this.parent = parent;
        this.original = settings;
        this.draft = settings;
        this.accept = accept;
        readFields();
    }

    private static Component label(String key) {

        return Component.translatable("rtg.regional." + key);
    }

    private void readFields() {

        var local = draft.biomes().get(biome);
        sizeText = Double.toString(local != null && local.size() != null ? local.size() : draft.size());
        blendingText = Double.toString(local != null && local.blending() != null ? local.blending() : draft.blending());
    }

    @Override
    protected void init() {

        if (catalogue == null) {
            catalogue = new ColourBiomeCatalogue(minecraft, draft.toJson());
        }

        int body = width - 32;
        if (picking) {
            var search = addRenderableWidget(new EditBox(font, 16, 64, body, 20, label("search")));
            search.setValue(query);
            search.setHint(label("search"));
            search.setResponder(this::search);
            List<String> matches = catalogue.matching("", query);
            int capacity = Math.max(1, (height - 152) / 24);
            pages = Math.max(1, (matches.size() + capacity - 1) / capacity);
            page = Math.min(page, pages - 1);
            for (int i = page * capacity; i < Math.min(matches.size(), (page + 1) * capacity); i++) {
                String id = matches.get(i);
                var text = Component.literal(ColourBiomeCatalogue.biomeName(id) + " (" + id + ")");
                if (draft.biomes().containsKey(id)) {
                    text.append(" *");
                }

                action(text, new BiomeChoice(id)::select, 16, 90 + (i % capacity) * 24, body)
                    .setTooltip(Tooltip.create(text));
            }

            action(Component.literal("<"), this::previous, 16, height - 56, 40).active = page > 0;
            action(Component.literal(">"), this::next, width - 56, height - 56, 40).active = page + 1 < pages;
            action(Component.translatable("gui.back"), this::back, 16, height - 28, body);
            return;
        }

        int half = (body - 4) / 2;
        action(label("global"), this::global, 16, 64, half);
        action(label("biomes"), this::pick, 20 + half, 64, half);
        field(true, 104);
        field(false, 148);
        done = action(Component.translatable("gui.done"), this::done, 16, height - 28, half);
        done.active = valid();
        action(Component.translatable("gui.cancel"), this::back, 20 + half, height - 28, half);
    }

    private void field(boolean size, int y) {

        var control = new Field(size);
        var number = addRenderableWidget(new EditBox(font, 16, y + 18, width - 156, 20,
            label(size ? "size" : "blending")));
        number.setMaxLength(32);
        number.setValue(size ? sizeText : blendingText);
        number.setResponder(control::change);
        number.active = accept != null;
        number.setTooltip(Tooltip.create(label(size ? "size.help" : "blending.help")));
        action(label(biome.isEmpty() ? "reset" : "inherit"), control::reset, width - 132, y + 18, 116)
            .active = accept != null;
    }

    private final class Field {

        private final boolean size;

        private Field(boolean size) {

            this.size = size;
        }

        private void change(String text) {

            if (size) {
                sizeText = text;
            }
            else {
                blendingText = text;
            }

            if (validNumber(text, size ? DecorationRegionSettings.SIZE : DecorationRegionSettings.BLENDING)) {
                set(Double.parseDouble(text));
            }

            if (done != null) {
                done.active = valid();
            }
        }

        private void set(Double value) {

            if (accept == null) {
                return;
            }

            if (biome.isEmpty()) {
                var range = size ? DecorationRegionSettings.SIZE : DecorationRegionSettings.BLENDING;
                double number = range.defaultValue();
                if (value != null) {
                    number = value;
                }

                draft = new DecorationRegionSettings(size ? number : draft.size(),
                    size ? draft.blending() : number, draft.biomes());
            }
            else {
                var local = draft.biomes().getOrDefault(biome, new DecorationRegionSettings.Override(null, null));
                draft = draft.with(biome, new DecorationRegionSettings.Override(size ? value : local.size(),
                    size ? local.blending() : value));
            }
        }

        private void reset(Button button) {

            set(null);
            var local = draft.biomes().get(biome);
            if (size) {
                sizeText = Double.toString(local != null && local.size() != null ? local.size() : draft.size());
            }
            else {
                blendingText = Double.toString(local != null && local.blending() != null
                    ? local.blending() : draft.blending());
            }

            rebuildWidgets();
        }
    }

    private static boolean validNumber(String text, CreationSettings.Range range) {

        try {
            return range.accepts(Double.parseDouble(text));
        }
        catch (NumberFormatException exception) {
            return false;
        }
    }

    private boolean valid() {

        return validNumber(sizeText, DecorationRegionSettings.SIZE)
            && validNumber(blendingText, DecorationRegionSettings.BLENDING);
    }

    private void global(Button button) {

        if (valid()) {
            biome = "";
            readFields();
            rebuildWidgets();
        }
    }

    private void pick(Button button) {

        if (valid()) {
            picking = true;
            rebuildWidgets();
        }
    }

    private final class BiomeChoice {

        private final String id;

        private BiomeChoice(String id) {

            this.id = id;
        }

        private void select(Button button) {

            biome = id;
            picking = false;
            readFields();
            rebuildWidgets();
        }
    }

    private void search(String text) {

        query = text;
        page = 0;
        rebuildWidgets();
        for (var child : children()) {
            if (child instanceof EditBox box) {
                setFocused(box);
                box.moveCursorToEnd(false);
                break;
            }
        }
    }

    private void previous(Button button) {

        page--;
        rebuildWidgets();
    }

    private void next(Button button) {

        page++;
        rebuildWidgets();
    }

    private void done(Button button) {

        if (!valid()) {
            return;
        }

        if (accept != null) {
            accept.accept(draft);
        }

        minecraft.setScreenAndShow(parent);
    }

    private void back(Button button) {

        onClose();
    }

    @Override
    public void onClose() {

        if (picking) {
            picking = false;
            rebuildWidgets();
        }
        else if (!draft.equals(original) || !valid()) {
            minecraft.setScreenAndShow(new ConfigConfirmScreen(this, this::discard,
                Component.translatable("rtg.config.discard_title"), Component.translatable("rtg.config.discard_help"),
                Component.translatable("rtg.config.discard")));
        }
        else {
            minecraft.setScreenAndShow(parent);
        }
    }

    private void discard(boolean confirmed) {

        minecraft.setScreenAndShow(confirmed ? parent : this);
    }

    private Button action(Component text, Button.OnPress press, int x, int y, int width) {

        return addRenderableWidget(new AdminButton(text, press, x, y, width, 20, AdminButton.Kind.ACTION));
    }

    @Override
    public boolean isPauseScreen() {

        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {

        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.text(font, title, 16, 12, AdminTheme.ALMOND, false);
        var help = font.split(label(picking ? "search.help" : "help"), width - 32);
        for (int i = 0; i < Math.min(3, help.size()); i++) {
            graphics.text(font, help.get(i), 16, 30 + i * 10, AdminTheme.ALMOND, false);
        }

        if (!picking) {
            String scope = biome.isEmpty() ? label("global").getString() : ColourBiomeCatalogue.biomeName(biome);
            graphics.text(font, font.plainSubstrByWidth(scope, width - 32), 16, 90, AdminTheme.ALMOND, false);
            var local = draft.biomes().get(biome);
            drawField(graphics, "size", 104, !biome.isEmpty() && (local == null || local.size() == null));
            drawField(graphics, "blending", 148, !biome.isEmpty() && (local == null || local.blending() == null));
            if (!valid()) {
                graphics.text(font, label("invalid"), 16, height - 48, AdminTheme.COPPER, false);
            }
        }
        else {
            graphics.text(font, Component.literal((page + 1) + " / " + pages), width / 2 - 16,
                height - 50, AdminTheme.ALMOND, false);
        }
    }

    private void drawField(GuiGraphicsExtractor graphics, String key, int y, boolean inherited) {

        var text = label(key).copy();
        if (inherited) {
            text.append(" / ").append(label("inherited"));
        }

        graphics.text(font, text, 16, y, AdminTheme.ALMOND, false);
    }
}
