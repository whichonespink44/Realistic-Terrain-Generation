package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

import net.minecraft.IdentifierException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits the selected brush's height, local-step and allowed-ground restrictions.
 *
 * <p>RecipeEditor supplies the current brush for each update. Ground choices can come from the
 * block picker or an advanced block and tag list. Invalid identifiers are reported through the
 * session without replacing the draft filter.</p>
 *
 * <p>These controls configure placement restrictions. The decoration's own runtime support and
 * survival checks still apply.</p>
 */
final class PlacementFilterEditor {

    private final WorkbenchEditingSession session;
    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private boolean groundPicker, groundAdvanced;
    private String groundSearch = "";

    PlacementFilterEditor(WorkbenchEditingSession session, RecipeEditorView view, RecipeEditor recipeEditor) {

        this.session = session;
        this.view = view;
        this.recipeEditor = recipeEditor;
    }

    void resetNavigation() {

        groundPicker = false;
        groundAdvanced = false;
    }

    String route() {

        return groundPicker + "/" + groundAdvanced;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    void build(Brush b) {

        var f = b.distribution().filters();
        if (groundPicker) {
            view.heading("Add Allowed Ground Block");
            view.row("< Placement filters", () -> {
                view.remember();
                groundPicker = false;
                view.rebuildEditor();
            });
            var search = view.textInput("Search blocks", groundSearch, 128, "Search block name or mod:block_id", value -> groundSearch = value);
            view.row("Search blocks", view::rebuildEditor);
            String query = groundSearch.trim().toLowerCase(Locale.ROOT);
            var matches = BuiltInRegistries.BLOCK.keySet().stream().filter(
                id -> !f.ground().contains(id.toString())).filter(
                id -> id.toString().contains(query) || BuiltInRegistries.BLOCK.getValue(
                    id).getName().getString().toLowerCase(Locale.ROOT).contains(query)).sorted(
                Comparator.comparing(id -> BuiltInRegistries.BLOCK.getValue(id).getName().getString())).toList();
            view.note(matches.size() + " matching blocks. The brush still checks whether placement is valid.");
            for (var id : matches) {
                var block = BuiltInRegistries.BLOCK.getValue(id);
                view.row(block.getName().getString() + " (" + id + ")", () -> {
                    var q = brush();
                    var entries = new ArrayList<>(q.distribution().filters().ground());
                    if (entries.size() < 64 && !entries.contains(id.toString())) {
                        entries.add(id.toString());
                        brush(q.filters(q.distribution().filters().ground(entries)));
                    }

                    view.remember();
                    groundPicker = false;
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.heading("Anchor placement filters");
        view.note(
            "Applied to ground/bed anchors, not canopy height. Step limit measures neighbouring column height differences over one block; -1 disables it.");
        filterNumber("Minimum Y", PlacementFilter::minY, f.minY(), -2048, 2048, -2048);
        filterNumber("Maximum Y", PlacementFilter::maxY, f.maxY(), -2048, 2048, 2048);
        filterNumber("Maximum local step", PlacementFilter::maxStep, f.maxStep(), -1, 16, -1);

        view.heading("Allowed ground blocks");
        view.note(
            f.ground().isEmpty() ? "Any ground supported by the brush is allowed." : "Placement is allowed on any listed block or tag. Native support rules still apply.");
        for (int i = 0; i < f.ground().size(); i++) {
            int index = i;
            String id = f.ground().get(i);
            String label = id;
            if (!id.startsWith("#") && BuiltInRegistries.BLOCK.containsKey(Identifier.parse(id))) {
                label = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)).getName().getString() + " (" + id + ")";
            }

            view.note(label);
            view.row("Remove allowed ground entry", () -> {
                var q = brush();
                var entries = new ArrayList<>(q.distribution().filters().ground());
                entries.remove(index);
                brush(q.filters(q.distribution().filters().ground(entries)));
                view.rebuildEditor();
            });
        }

        if (f.ground().size() < 64) {
            view.row("Add Allowed Ground Block", () -> {
                view.remember();
                groundSearch = "";
                groundPicker = true;
                view.rebuildEditor();
            });
        }

        view.row(groundAdvanced ? "Hide advanced IDs / tags" : "Advanced IDs / tags", () -> {
            groundAdvanced = !groundAdvanced;
            view.rebuildEditor();
        });
        if (groundAdvanced) {
            view.note(
                "Allowed ground: comma-separated block IDs or #tags; blank allows any ground supported by the brush. Entries are alternatives.");
            var box = view.textInput("Allowed ground", String.join(", ", f.ground()), 4096, null, null);
            view.row("Set ground filter", () -> {
                try {
                    var valuesList = Arrays.stream(box.get().split(",")).map(String::trim).filter(
                        v -> !v.isEmpty()).toList();
                    var q = brush();
                    brush(q.filters(q.distribution().filters().ground(valuesList)));
                    session.error("");
                    view.rebuildEditor();
                }
                catch (IllegalArgumentException | IdentifierException e) {
                    session.error("Invalid ground filter: " + e.getMessage());
                }
            });
        }

        view.row("Clear placement filters", () -> {
            brush(brush().filters(PlacementFilter.defaults()));
            view.rebuildEditor();
        });
    }

    @FunctionalInterface
    private interface FilterEdit {

        PlacementFilter apply(PlacementFilter settings, int value);
    }

    private void filterNumber(String label, FilterEdit edit, int value, int min, int max, int reset) {

        view.number(label, value, min, max, "Ground anchor restriction.", v -> {
            var q = brush();
            brush(q.filters(edit.apply(q.distribution().filters(), (int) Math.round(v))));
        }, v -> Integer.toString((int) Math.round(v)), () -> {
            var q = brush();
            brush(q.filters(edit.apply(q.distribution().filters(), reset)));
        });
    }

}
