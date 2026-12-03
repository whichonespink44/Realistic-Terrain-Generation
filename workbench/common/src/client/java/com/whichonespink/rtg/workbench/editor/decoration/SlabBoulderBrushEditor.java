package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Locale;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulderSettings;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;

/**
 * Edits slab-boulder shape, distribution and weighted material choices.
 *
 * <p>Height controls display blocks but store integer half-block units in SlabBoulderSettings.
 * Conversions at the control boundary retain that precision. Each callback updates the current
 * brush through RecipeEditor.</p>
 *
 * <p>The material picker uses the slab-boulder material catalogue and shares its search and
 * add-variant state with other brush families.</p>
 */
final class SlabBoulderBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final BrushMaterialPickerState materialPicker;

    SlabBoulderBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor, BrushMaterialPickerState materialPicker) {

        this.view = view;
        this.recipeEditor = recipeEditor;
        this.materialPicker = materialPicker;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    void build(Brush b) {

        var settings = b.settings(SlabBoulderSettings.class);
        if (materialPicker.addingVariant) {
            view.row("< Brush settings", () -> {
                view.remember();
                materialPicker.addingVariant = false;
                view.rebuildEditor();
            });
            for (String id : SlabBoulders.materials()) {
                view.row(id, () -> {
                    view.remember();
                    var q = brush();
                    var list = new ArrayList<>(q.settings(SlabBoulderSettings.class).palette());
                    if (list.size() < 64) {
                        list.add(new WeightedBlock(id, 50));
                    }

                    brush(q.withSettings(q.settings(SlabBoulderSettings.class).palette(list)));
                    materialPicker.addingVariant = false;
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.note(
            "Compact slab piles on level ground. Width includes all protrusions; height is the entire pile. Place before grass/flowers. Double slabs share one material.");
        view.number("Attempts / chunk", b.attempts(), 0, 32, "Candidate piles; occupied or unsupported sites are skipped.",
            v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(v, q.patchScale(), q.patchStrength())));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(1, q.patchScale(), q.patchStrength())));
            });
        view.number("Patch scale", b.patchScale(), 8, 512, "Noise wavelength.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), v, q.patchStrength())));
        }, v -> "" + (int) v, () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), 64, q.patchStrength())));
        });
        view.number("Patch strength", b.patchStrength(), 0, 1, "Zero disables noise filtering.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), v)));
        }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), .5)));
        });
        slabNumber("Minimum height", SlabBoulderSettings::minHeight, settings.minHeight(), 1, 14, 2, true);
        slabNumber("Maximum height", SlabBoulderSettings::maxHeight, settings.maxHeight(), 1, 14, 3, true);
        slabNumber("Minimum width", SlabBoulderSettings::minWidth, settings.minWidth(), 1, 7, 2, false);
        slabNumber("Maximum width", SlabBoulderSettings::maxWidth, settings.maxWidth(), 1, 7, 4, false);

        view.heading("Slab palette: weights within each pile");
        for (int i = 0; i < settings.palette().size(); i++) {
            int index = i;
            var v = settings.palette().get(i);
            view.number(v.block() + " weight", v.weight(), 0, 100,
                "Relative material frequency; a double slab uses one material for both halves.",
                n -> slabWeight(index, (int) Math.round(n)), n -> "" + Math.round(n), () -> slabWeight(index, 50));
            view.row("Remove " + v.block(), () -> {
                var q = brush();
                var list = new ArrayList<>(q.settings(SlabBoulderSettings.class).palette());
                list.remove(index);
                brush(q.withSettings(q.settings(SlabBoulderSettings.class).palette(list)));
                view.rebuildEditor();
            });
        }

        view.row("Add slab material", () -> {
            view.remember();
            materialPicker.addingVariant = true;
            view.rebuildEditor();
        });
    }

    private void slabWeight(int index, int weight) {

        var q = brush();
        var list = new ArrayList<>(q.settings(SlabBoulderSettings.class).palette());
        list.set(index, new WeightedBlock(list.get(index).block(), weight));
        brush(q.withSettings(q.settings(SlabBoulderSettings.class).palette(list)));
    }

    @FunctionalInterface
    private interface SlabEdit {

        SlabBoulderSettings apply(SlabBoulderSettings settings, int value);
    }

    private void slabNumber(String label, SlabEdit edit, int value, int min, int max, int reset, boolean halfBlocks) {

        String help;
        if (halfBlocks) {
            help = "Half-block steps; total vertical size including every slab.";
        }
        else {
            help = "Whole-block bounds for both width and depth.";
        }

        view.number(label, value, min, max, help, v -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(SlabBoulderSettings.class), (int) Math.round(v))));
        }, v -> halfBlocks ? String.format(Locale.ROOT, "%.1f", Math.round(v) / 2.0) : "" + Math.round(v), () -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(SlabBoulderSettings.class), reset)));
        });
    }

}
