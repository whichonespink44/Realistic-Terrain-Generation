package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.surface.water.CoastalCliffPalettes;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits shared cliff beds against the current authoring draft. Picker navigation doesn't save changes.
 * Block choices include every registered block. Frozen cliffs use the same layers without fixed material overrides.
 */
public final class CliffPaletteEditor {

    private final WorkbenchEditingSession session;
    private final SurfaceEditorView view;
    private CoastalCliffStyle.Family family;
    private int picking = -1;
    private String search = "";

    public CliffPaletteEditor(WorkbenchEditingSession session, SurfaceEditorView view) {

        this.session = session;
        this.view = view;
    }

    public String route() {

        return family + "/" + picking;
    }

    public void resetNavigation() {

        family = null;
        picking = -1;
        search = "";
    }

    public void build() {

        if (family == null) {
            view.heading("Cliff palettes");
            view.note("Shared by all styled cliffs. Badlands keep their own surfaces.");
            for (var value : CoastalCliffStyle.Family.values()) {
                view.row(label(value), new FamilyChoice(value));
            }

            return;
        }

        if (picking >= 0) {
            buildPicker();
            return;
        }

        view.row("< Cliff palettes", this::backToFamilies);
        view.heading(label(family) + " cliff palette");
        view.note("Layers repeat vertically in this order. Thickness changes the repeat height, not cliff height.");
        if (family == CoastalCliffStyle.Family.FROZEN) {
            view.note("Ice layers cover the face. Gentle tops retain their biome surface treatment.");
        }

        view.row("Reset palette", this::resetPalette);
        var palette = current();
        for (int i = 0; i < palette.layers().size(); i++) {
            var layer = palette.layers().get(i);
            var controls = new LayerControls(i);
            view.row("Layer " + (i + 1) + ": " + layer.block(), controls::pick);
            view.number("Layer " + (i + 1) + " thickness", layer.thickness(), 1, 32,
                "Vertical thickness in blocks. Apply and regenerate to see changes.", controls::thickness,
                CliffPaletteEditor::formatThickness, controls::resetThickness);
        }
    }

    private static String label(CoastalCliffStyle.Family value) {

        return switch (value) {
            case PALE -> "Pale";
            case DARK -> "Dark";
            case WARM -> "Warm";
            case FROZEN -> "Frozen";
        };
    }

    private static String formatThickness(double value) {

        return Math.round(value) + " blocks";
    }

    private CoastalCliffPalettes.Palette current() {

        return session.draft().coast().palettes().palette(family);
    }

    private void save(CoastalCliffPalettes.Palette value) {

        var coast = session.draft().coast();
        session.edit(session.draft().withCoast(coast.withPalettes(coast.palettes().with(family, value))));
    }

    private void backToFamilies() {

        view.remember();
        resetNavigation();
        view.rebuildEditor();
    }

    private void resetPalette() {

        save(CoastalCliffPalettes.defaults().palette(family));
        view.rebuildEditor();
    }

    private void closePicker() {

        view.remember();
        picking = -1;
        search = "";
        view.rebuildEditor();
    }

    private void changeSearch(String value) {

        search = value;
    }

    private void buildPicker() {

        view.row("< Palette", this::closePicker);
        view.heading(label(family) + ": layer " + (picking + 1));
        view.search(search, "Search block name or mod:block_id", this::changeSearch);
        view.row("Search blocks", view::rebuildEditor);
        view.note("Uses the default block state. Blocks retain their normal gravity and survival behaviour.");
        String query = search.trim().toLowerCase(Locale.ROOT);
        var ids = new ArrayList<>(BuiltInRegistries.BLOCK.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));
        for (var id : ids) {
            String name = BuiltInRegistries.BLOCK.getValue(id).getName().getString();
            if (id.toString().contains(query) || name.toLowerCase(Locale.ROOT).contains(query)) {
                view.row(name + " / " + id, new BlockChoice(id.toString()));
            }
        }
    }

    private final class FamilyChoice implements Runnable {

        private final CoastalCliffStyle.Family value;

        private FamilyChoice(CoastalCliffStyle.Family value) {

            this.value = value;
        }

        @Override
        public void run() {

            view.remember();
            family = value;
            picking = -1;
            search = "";
            view.rebuildEditor();
        }
    }

    private final class BlockChoice implements Runnable {

        private final String id;

        private BlockChoice(String id) {

            this.id = id;
        }

        @Override
        public void run() {

            var palette = current();
            save(palette.with(picking, new CoastalCliffPalettes.Layer(id, palette.layers().get(picking).thickness())));
            closePicker();
        }
    }

    private final class LayerControls {

        private final int index;

        private LayerControls(int index) {

            this.index = index;
        }

        private void pick() {

            view.remember();
            picking = index;
            search = "";
            view.rebuildEditor();
        }

        private void thickness(double value) {

            var palette = current();
            save(palette.with(index, new CoastalCliffPalettes.Layer(palette.layers().get(index).block(),
                (int) Math.round(value))));
        }

        private void resetThickness() {

            var defaults = CoastalCliffPalettes.defaults().palette(family).layers();
            int value = 1;
            if (index < defaults.size()) {
                value = defaults.get(index).thickness();
            }

            thickness(value);
        }
    }
}
