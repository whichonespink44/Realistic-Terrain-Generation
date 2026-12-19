package com.whichonespink.rtg.workbench.editor;

import java.util.TreeMap;

import com.whichonespink.rtg.surface.SurfaceBook;

public record RegionalPatchScale(WorkbenchEditingSession session, WorkbenchEditorView view, String biome) {

    public void build() {

        var book = session.draft().surface().ground();
        var scale = book.patchScale();
        if (biome == null) {
            view.heading("Regional surfaces");
            view.number("Default patch scale", scale == null ? 32 : scale.blocks(), 1, 1024,
                "Larger values make broader patches within transitions. Region size is unchanged.",
                this::change, RegionalPatchScale::label, this::reset);
        }
        else if (scale == null || !scale.biomes().containsKey(biome)) {
            view.note("Patch scale inherits " + label(book.patchScale(biome)) + " from Surface defaults.");
            view.row("Override patch scale", this::override);
        }
        else {
            view.number("Patch scale", book.patchScale(biome), 1, 1024,
                "Patch scale for this biome only. Reset to inherit the global setting.",
                this::change, RegionalPatchScale::label, this::reset);
            view.row("Inherit patch scale", this::reset);
        }
    }

    private static String label(double value) {

        return value + " blocks";
    }

    private void override() {

        change(session.draft().surface().ground().patchScale(biome));
        view.rebuildEditor();
    }

    private void reset() {

        write(null);
        view.rebuildEditor();
    }

    private void change(double value) {

        write(value);
    }

    private void write(Double value) {

        var draft = session.draft();
        var book = draft.surface().ground();
        var scale = book.patchScale();
        double global = scale == null ? 32 : scale.blocks();
        var local = new TreeMap<String, Double>();
        if (scale != null) {
            local.putAll(scale.biomes());
        }

        if (biome == null) {
            global = value == null ? 32 : value;
        }
        else if (value == null) {
            local.remove(biome);
        }
        else {
            local.put(biome, value);
        }

        var updated = global == 32 && local.isEmpty() ? null : new SurfaceBook.PatchScale(global, local);
        var ground = new SurfaceBook(book.biomes(), book.water(), book.base(), book.steppedSnow(), book.features(),
            book.initialSnow(), book.variants(), updated);
        session.edit(draft.withSurface(draft.surface().ground(ground)));
    }
}
