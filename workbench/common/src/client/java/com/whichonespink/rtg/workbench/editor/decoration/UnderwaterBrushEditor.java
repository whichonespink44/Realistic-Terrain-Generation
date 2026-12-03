package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterPlacementSettings;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Edits underwater brush distribution, material weights and water-placement settings.
 *
 * <p>The brush type supplies its defaults through UnderwaterBrushes. Callbacks update the current
 * brush through RecipeEditor, while the material picker shares search and add-variant state with
 * other brush families.</p>
 *
 * <p>The saved depth and bank restrictions guide placement. Runtime support checks still decide
 * whether a selected material can actually be placed.</p>
 */
final class UnderwaterBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final BrushMaterialPickerState materialPicker;

    UnderwaterBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor, BrushMaterialPickerState materialPicker) {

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

        var s = b.settings(UnderwaterSettings.class);
        var defaults = UnderwaterBrushes.create(b.type());
        if (materialPicker.addingVariant) {
            view.row("< Underwater settings", () -> {
                view.remember();
                materialPicker.addingVariant = false;
                view.rebuildEditor();
            });
            var search = view.textInput("Search blocks", materialPicker.search, 128, null, v -> materialPicker.search = v);
            view.row("Search blocks", view::rebuildEditor);
            String query = materialPicker.search.trim().toLowerCase(Locale.ROOT);
            for (var block : BuiltInRegistries.BLOCK) {
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                if (!id.contains(query) && !block.getName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }

                view.row(block.getName().getString() + " (" + id + ")", () -> {
                    view.remember();
                    var q = brush();
                    var list = new ArrayList<>(q.settings(UnderwaterSettings.class).palette());
                    if (list.size() < 32) {
                        list.add(new WeightedBlock(id, 50));
                    }

                    brush(q.withSettings(q.settings(UnderwaterSettings.class).palette(list)));
                    materialPicker.addingVariant = false;
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.note(
            "Normal biome target only. Supported river-bed objects; failed sites are skipped. Rocks/stones require slabs; logs require logs; roots require waterloggable solid blocks; plants/debris require underwater survival. Invalid palette choices are skipped.");
        view.number("Attempts / chunk", b.attempts(), 0, 32, "Candidate clusters, not guaranteed placements.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(v, q.patchScale(), q.patchStrength())));
        }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(defaults.attempts(), q.patchScale(), q.patchStrength())));
        });
        view.number("Patch scale", b.patchScale(), 8, 512, "Distribution noise wavelength.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), v, q.patchStrength())));
        }, v -> "" + Math.round(v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), 64, q.patchStrength())));
        });
        view.number("Patch strength", b.patchStrength(), 0, 1, "Higher values leave more gaps between clusters.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), v)));
        }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), .3)));
        });
        var d = defaults.settings(UnderwaterSettings.class);
        underwaterNumber("Scatter radius", UnderwaterSettings::spread, s.spread(), 0, 6, d.spread());
        underwaterNumber("Samples / attempt", UnderwaterSettings::samples, s.samples(), 1, 32, d.samples());

        if (!b.type().equals("rtg:river_seagrass") && !b.type().equals("rtg:river_debris")) {
            underwaterNumber("Minimum footprint / length", UnderwaterSettings::minSize, s.minSize(), 1, 8, d.minSize());
            underwaterNumber("Maximum footprint / length", UnderwaterSettings::maxSize, s.maxSize(), 1, 8, d.maxSize());
        }

        if (b.type().equals("rtg:submerged_rocks") || b.type().equals("rtg:river_stones")) {
            underwaterNumber("Minimum rock height (half blocks)", UnderwaterSettings::minHeight,
                s.minHeight(), 1, 6, d.minHeight());
            underwaterNumber("Maximum rock height (half blocks)", UnderwaterSettings::maxHeight,
                s.maxHeight(), 1, 6, d.maxHeight());
        }

        view.note("Up to 128 blocks covers seabeds down to Y-64 at normal sea level.");
        underwaterNumber("Minimum water depth", UnderwaterSettings::minDepth,
            s.minDepth(), 1, UnderwaterPlacementSettings.MAX_WATER_DEPTH, d.minDepth());
        underwaterNumber("Maximum water depth", UnderwaterSettings::maxDepth,
            s.maxDepth(), 1, UnderwaterPlacementSettings.MAX_WATER_DEPTH, d.maxDepth());
        underwaterNumber("Near-bank search radius (0: anywhere)", UnderwaterSettings::bankReach,
            s.bankReach(), 0, 12, d.bankReach());

        view.heading("Weighted material palette");
        for (int i = 0; i < s.palette().size(); i++) {
            int k = i;
            var v = s.palette().get(i);
            view.number(v.block() + " weight", v.weight(), 0, 100, "Relative selection weight; all zero disables placement.",
                n -> {
                    var q = brush();
                    var list = new ArrayList<>(q.settings(UnderwaterSettings.class).palette());
                    list.set(k, new WeightedBlock(list.get(k).block(), (int) Math.round(n)));
                    brush(q.withSettings(q.settings(UnderwaterSettings.class).palette(list)));
                }, n -> "" + Math.round(n), () -> {
                    var q = brush();
                    var list = new ArrayList<>(q.settings(UnderwaterSettings.class).palette());
                    list.set(k, new WeightedBlock(list.get(k).block(), 50));
                    brush(q.withSettings(q.settings(UnderwaterSettings.class).palette(list)));
                });
            view.row("Remove " + v.block(), () -> {
                var q = brush();
                var list = new ArrayList<>(q.settings(UnderwaterSettings.class).palette());
                list.remove(k);
                brush(q.withSettings(q.settings(UnderwaterSettings.class).palette(list)));
                view.rebuildEditor();
            });
        }

        view.row("Add material", () -> {
            view.remember();
            materialPicker.addingVariant = true;
            materialPicker.search = "";
            view.rebuildEditor();
        });
    }

    @FunctionalInterface
    private interface UnderwaterEdit {

        UnderwaterSettings apply(UnderwaterSettings settings, int value);
    }

    private void underwaterNumber(String label, UnderwaterEdit edit, int value, int min, int max, int reset) {

        view.number(label, value, min, max,
            "Bounded placement setting. Depth is measured from bed to water surface; a nonzero bank radius requires nearby dry natural ground.",
            v -> {
                var q = brush();
                brush(q.withSettings(edit.apply(q.settings(UnderwaterSettings.class), (int) Math.round(v))));
            }, v -> "" + Math.round(v), () -> {
                var q = brush();
                brush(q.withSettings(edit.apply(q.settings(UnderwaterSettings.class), reset)));
            });
    }

}
