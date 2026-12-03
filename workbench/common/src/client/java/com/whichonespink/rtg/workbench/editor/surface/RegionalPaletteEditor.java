package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.surface.rock.RegionalRockPalettes;
import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;

/**
 * Edits regional rock roles without changing the shading pattern or cover materials.
 */
final class RegionalPaletteEditor {

    private final SurfaceEditorView view;
    private final Runnable close;
    private RockSurfaceSettings current;
    private Consumer<RockSurfaceSettings> save;
    private RegionalRockPalettes.Family family;
    private int picking = -1;
    private String search = "";

    RegionalPaletteEditor(SurfaceEditorView view, Runnable close) {

        this.view = view;
        this.close = close;
    }

    void reset() {

        family = null;
        picking = -1;
        search = "";
    }

    String route() {

        return family + "/" + picking;
    }

    void build(RockSurfaceSettings settings, Consumer<RockSurfaceSettings> change) {

        current = settings;
        save = change;
        if (picking >= 0) {
            picker();
            return;
        }

        if (family == null) {
            view.row("< Surface shading", close);
            view.heading("Regional rock palettes");
            view.note(
                "Broad regions vary rock materials. Shading shapes and grass, dirt and snow cover stay the same.");
            view.row("Regional palettes: " + (palettes().enabled() ? "ON" : "OFF"), this::toggle);
            view.note("Used by slope-based treatments. Layered and original shading retain their existing palettes.");
            for (var value : RegionalRockPalettes.Family.values()) {
                view.row(label(value), new FamilyChoice(value));
            }

            return;
        }

        view.row("< Regional rock palettes", this::back);
        view.heading(label(family) + " rock palette");
        view.note("Materials fill the existing shading roles; these are not vertical layers.");
        if (family == RegionalRockPalettes.Family.NORMAL) {
            view.note("Normal shares the treatment's ordinary palette, also used when regional palettes are OFF.");
        }

        int mode = current.treatmentIndex();
        for (int slot = 0; slot < 8; slot++) {
            if (slot == 2 || slot == 6 || slot == 7) {
                continue;
            }

            String block = family == RegionalRockPalettes.Family.NORMAL
                ? current.material(slot) : palettes().palette(family).get(slot);
            view.row(WorkbenchRockSurfaceControls.materialLabel(mode, slot) + ": " + block, new MaterialChoice(slot));
        }
    }

    private RegionalRockPalettes palettes() {

        if (current.regional() == null) {
            return RegionalRockPalettes.defaults();
        }

        return current.regional();
    }

    private void toggle() {

        save.accept(current.withRegional(palettes().enabled(!palettes().enabled())));
        view.rebuildEditor();
    }

    private static String label(RegionalRockPalettes.Family value) {

        return switch (value) {
            case NORMAL -> "Normal";
            case DARK -> "Dark";
        };
    }

    private void back() {

        view.remember();
        reset();
        view.rebuildEditor();
    }

    private void closePicker() {

        picking = -1;
        view.rebuildEditor();
    }

    private void search(String value) {

        search = value;
    }

    private void picker() {

        view.row("< " + label(family) + " rock palette", this::closePicker);
        view.search(search, "Search block name or mod:block_id", this::search);
        view.row("Search blocks", view::rebuildEditor);
        view.note("All registered blocks; default states and normal block behaviour apply.");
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

        private final RegionalRockPalettes.Family value;

        private FamilyChoice(RegionalRockPalettes.Family value) {

            this.value = value;
        }

        public void run() {

            family = value;
            view.rebuildEditor();
        }
    }

    private final class MaterialChoice implements Runnable {

        private final int slot;

        private MaterialChoice(int slot) {

            this.slot = slot;
        }

        public void run() {

            picking = slot;
            search = "";
            view.rebuildEditor();
        }
    }

    private final class BlockChoice implements Runnable {

        private final String block;

        private BlockChoice(String block) {

            this.block = block;
        }

        public void run() {

            if (family == RegionalRockPalettes.Family.NORMAL) {
                save.accept(current.material(picking, block));
            }
            else {
                save.accept(current.withRegional(palettes().material(family, picking, block)));
            }

            closePicker();
        }
    }
}
