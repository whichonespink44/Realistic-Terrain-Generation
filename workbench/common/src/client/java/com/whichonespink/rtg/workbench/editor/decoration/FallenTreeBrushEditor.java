package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTreeSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;

/**
 * Edits fallen-tree length bounds, distribution and weighted block variants.
 *
 * <p>The searchable material picker offers registered blocks suitable for static decoration. It shares search and add-variant state with other brush families.</p>
 *
 * <p>Callbacks read the current FallenTreeSettings before changing a field and replace the brush
 * through RecipeEditor. The generator remains responsible for finding a valid placement.</p>
 */
final class FallenTreeBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final BrushMaterialPickerState materialPicker;

    FallenTreeBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor, BrushMaterialPickerState materialPicker) {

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

    private void searchChanged(String value) {

        materialPicker.search = value;
    }

    void build(Brush b) {

        if (materialPicker.addingVariant) {
            view.row("< Brush settings", () -> {
                view.remember();
                materialPicker.addingVariant = false;
                view.rebuildEditor();
            });
            view.textInput("Search blocks", materialPicker.search, 128, "Search name or mod:block_id", this::searchChanged);
            view.row("Search blocks", view::rebuildEditor);
            view.note("Axis-bearing blocks follow the trunk direction. Air, fluids and block entities cannot be used.");
            String query = materialPicker.search.trim().toLowerCase(Locale.ROOT);
            for (var block : BuiltInRegistries.BLOCK) {
                var state = block.defaultBlockState();
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                if (FallenTrees.acceptsMaterial(state) && (id.contains(query)
                    || block.getName().getString().toLowerCase(Locale.ROOT).contains(query))) {
                    view.row(id, () -> {
                        view.remember();
                        var v = new ArrayList<>(brush().settings(FallenTreeSettings.class).variants());
                        if (v.size() < 64) {
                            v.add(new WeightedBlock(id, 50));
                            brush(brush().withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(), brush().settings(FallenTreeSettings.class).maxLength(), v)));
                        }

                        materialPicker.addingVariant = false;
                        view.rebuildEditor();
                    });
                }
            }

            return;
        }

        view.number("Attempts / chunk", b.attempts(), 0, 32,
            "Candidate locations, not guaranteed trees. Shared by all variants.", v -> brush(
                brush().distribution(new BrushDistribution(v, brush().patchScale(),
                    brush().patchStrength())).withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(), brush().settings(FallenTreeSettings.class).maxLength(), brush().settings(FallenTreeSettings.class).variants()))), v -> String.format(Locale.ROOT, "%.2f", v), () -> brush(
                brush().distribution(new BrushDistribution(2, brush().patchScale(),
                    brush().patchStrength())).withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(), brush().settings(FallenTreeSettings.class).maxLength(), brush().settings(FallenTreeSettings.class).variants()))));
        view.number("Minimum length", b.settings(FallenTreeSettings.class).minLength(), 2, 16,
            "Straight horizontal trunks, fully supported on suitable ground.", v -> {
                var q = brush();
                int n = (int) Math.round(v);
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    q.patchStrength())).withSettings(new FallenTreeSettings(n, Math.max(n,
                    q.settings(FallenTreeSettings.class).maxLength()), q.settings(FallenTreeSettings.class).variants())));
            }, v -> "" + (int) Math.round(v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    q.patchStrength())).withSettings(new FallenTreeSettings(3, Math.max(3,
                    q.settings(FallenTreeSettings.class).maxLength()), q.settings(FallenTreeSettings.class).variants())));
            });
        view.number("Maximum length", b.settings(FallenTreeSettings.class).maxLength(), 2, 16,
            "The full tree must fit; no partial trunks are placed.", v -> {
                var q = brush();
                int n = (int) Math.round(v);
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    q.patchStrength())).withSettings(new FallenTreeSettings(Math.min(n,
                    q.settings(FallenTreeSettings.class).minLength()), n, q.settings(FallenTreeSettings.class).variants())));
            }, v -> "" + (int) Math.round(v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    q.patchStrength())).withSettings(new FallenTreeSettings(Math.min(7,
                    q.settings(FallenTreeSettings.class).minLength()), 7, q.settings(FallenTreeSettings.class).variants())));
            });
        view.number("Patch scale", b.patchScale(), 8, 512, "OpenSimplex2S scale in blocks, not an exact patch diameter.",
            v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), v,
                    q.patchStrength())).withSettings(new FallenTreeSettings(q.settings(FallenTreeSettings.class).minLength(),
                    q.settings(FallenTreeSettings.class).maxLength(), q.settings(FallenTreeSettings.class).variants())));
            }, v -> "" + (int) v, () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), 64,
                    q.patchStrength())).withSettings(new FallenTreeSettings(q.settings(FallenTreeSettings.class).minLength(),
                    q.settings(FallenTreeSettings.class).maxLength(), q.settings(FallenTreeSettings.class).variants())));
            });
        view.number("Patch strength", b.patchStrength(), 0, 1,
            "0: uniform attempts. 1: noise-filtered patches and clearings. Filtering reduces the total number of attempts.",
            v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    v)).withSettings(new FallenTreeSettings(q.settings(FallenTreeSettings.class).minLength(),
                    q.settings(FallenTreeSettings.class).maxLength(), q.settings(FallenTreeSettings.class).variants())));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(),
                    0)).withSettings(new FallenTreeSettings(q.settings(FallenTreeSettings.class).minLength(),
                    q.settings(FallenTreeSettings.class).maxLength(), q.settings(FallenTreeSettings.class).variants())));
            });
        view.heading("Weighted log variants");
        view.note(
            "Weights are relative selection chances per attempt. All zero means no trees. Failed attempts do not retry another variant.");
        for (int i = 0; i < b.settings(FallenTreeSettings.class).variants().size(); i++) {
            int index = i;
            var v = b.settings(FallenTreeSettings.class).variants().get(i);
            view.number(v.block() + " weight", v.weight(), 0, 100, "Selection weight, not guaranteed successful placements.",
                value -> {
                    var list = new ArrayList<>(brush().settings(FallenTreeSettings.class).variants());
                    list.set(index, new WeightedBlock(list.get(index).block(), (int) Math.round(value)));
                    brush(brush().withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(),
                        brush().settings(FallenTreeSettings.class).maxLength(), list)));
                }, value -> "" + (int) Math.round(value), () -> {
                    var list = new ArrayList<>(brush().settings(FallenTreeSettings.class).variants());
                    list.set(index, new WeightedBlock(list.get(index).block(), 50));
                    brush(brush().withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(),
                        brush().settings(FallenTreeSettings.class).maxLength(), list)));
                });
            view.row("Remove " + v.block(), () -> {
                var list = new ArrayList<>(brush().settings(FallenTreeSettings.class).variants());
                list.remove(index);
                brush(brush().withSettings(new FallenTreeSettings(brush().settings(FallenTreeSettings.class).minLength(),
                    brush().settings(FallenTreeSettings.class).maxLength(), list)));
                view.rebuildEditor();
            });
        }

        view.row("Add block variant", () -> {
            view.remember();
            materialPicker.addingVariant = true;
            view.rebuildEditor();
        });

    }

}
