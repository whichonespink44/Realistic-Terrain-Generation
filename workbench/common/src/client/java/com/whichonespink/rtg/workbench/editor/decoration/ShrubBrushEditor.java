package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.UnaryOperator;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.RotatedPillarBlock;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.feature.shrub.ShrubSettings;

/**
 * Edits shrub bounds, distribution and weighted wood-and-leaves pairs.
 *
 * <p>A palette entry is a pair rather than two independent material lists. Editing one material
 * keeps its partner and weight intact. Callbacks replace the current brush through RecipeEditor.</p>
 *
 * <p>This editor owns the selected pair and material picker. Those selections are navigation
 * state and aren't written into the saved shrub settings.</p>
 */
final class ShrubBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final Runnable resetTreeSelection;
    private int shrubPalette = -1;
    private boolean shrubLeaves;

    ShrubBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor, Runnable resetTreeSelection) {

        this.view = view;
        this.recipeEditor = recipeEditor;
        this.resetTreeSelection = resetTreeSelection;
    }

    void resetSelection() {

        shrubPalette = -1;
    }

    String route() {

        if (shrubPalette < 0) {
            return "settings";
        }

        return shrubPalette + "/" + shrubLeaves;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    @FunctionalInterface
    private interface ShrubEdit {

        ShrubSettings apply(ShrubSettings settings, int value);
    }

    private void shrubNumber(String label, ShrubEdit edit, int value, int min, int max, int reset,
                             String help) {

        view.number(label, value, min, max, help, v -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(ShrubSettings.class), (int) Math.round(v))));
        }, v -> Integer.toString((int) Math.round(v)), () -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(ShrubSettings.class), reset)));
        });
    }

    private void shrubVariant(int index, UnaryOperator<ShrubSettings.Palette> change) {

        var q = brush();
        var settings = q.settings(ShrubSettings.class);
        var variants = new ArrayList<>(settings.variants());
        variants.set(index, change.apply(variants.get(index)));
        brush(q.withSettings(settings.variants(variants)));
    }

    void build(Brush b) {

        var settings = b.settings(ShrubSettings.class);
        if (shrubPalette >= 0 && shrubPalette < settings.variants().size()) {
            view.heading(shrubLeaves ? "Choose leaves" : "Choose log or wood");
            view.row("< Shrub settings", () -> {
                view.remember();
                shrubPalette = -1;
                resetTreeSelection.run();
                view.rebuildEditor();
            });
            for (var block : BuiltInRegistries.BLOCK) {
                var state = block.defaultBlockState();
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                boolean eligible;
                if (shrubLeaves) {
                    eligible = state.is(BlockTags.LEAVES);
                }
                else {
                    eligible = state.is(BlockTags.LOGS) && !id.contains("stripped")
                        && state.hasProperty(RotatedPillarBlock.AXIS);
                }

                if (eligible) {
                    view.row(id, () -> {
                        view.remember();
                        shrubVariant(shrubPalette,
                            v -> new ShrubSettings.Palette(shrubLeaves ? v.wood() : id, shrubLeaves ? id : v.leaves(),
                                v.weight()));
                        shrubPalette = -1;
                        resetTreeSelection.run();
                        view.rebuildEditor();
                    });
                }
            }

            return;
        }

        view.note(
            "Dimensions include leaves. One-block shrubs are low; taller shrubs have covered wood centres. Whole shrubs must fit before placement.");
        view.number("Attempts / chunk", b.attempts(), 0, 32,
            "Shared by every material pair. Failed placements are not retried.", v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(v, q.patchScale(), q.patchStrength())));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(6, q.patchScale(), q.patchStrength())));
            });
        var defaults = ShrubSettings.defaults();
        shrubNumber("Minimum height", ShrubSettings::minHeight, settings.minHeight(),
            1, 4, defaults.minHeight(),
            "Whole-shrub bounds in blocks, including foliage. Height is checked against local ground.");
        shrubNumber("Maximum height", ShrubSettings::maxHeight, settings.maxHeight(),
            1, 4, defaults.maxHeight(),
            "Whole-shrub bounds in blocks, including foliage. Height is checked against local ground.");
        shrubNumber("Minimum diameter", ShrubSettings::minDiameter, settings.minDiameter(),
            3, 7, defaults.minDiameter(),
            "Whole-shrub bounds in blocks, including foliage. Height is checked against local ground.");
        shrubNumber("Maximum diameter", ShrubSettings::maxDiameter, settings.maxDiameter(),
            3, 7, defaults.maxDiameter(),
            "Whole-shrub bounds in blocks, including foliage. Height is checked against local ground.");
        shrubNumber("Extra clearance", ShrubSettings::spacing, settings.spacing(),
            0, 4, defaults.spacing(),
            "Extra horizontal clearance from nearby wood and foliage at shrub height.");
        view.number("Patch scale", b.patchScale(), 8, 512, "OpenSimplex2S scale in blocks, not an exact patch diameter.",
            v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), v, q.patchStrength())));
            }, v -> "" + (int) v, () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), 64, q.patchStrength())));
            });
        view.number("Patch strength", b.patchStrength(), 0, 1,
            "0: uniform attempts. 1: noise-filtered patches and clearings. Filtering reduces overall density.", v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), v)));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), .65)));
            });
        view.heading("Weighted wood / leaves pairs");
        view.note("Independent of trees. Weights are relative chances per attempt; all zero disables placement.");
        for (int i = 0; i < settings.variants().size(); i++) {
            int index = i;
            var v = settings.variants().get(i);
            view.row("Wood: " + v.wood(), () -> {
                view.remember();
                shrubPalette = index;
                shrubLeaves = false;
                view.rebuildEditor();
            });
            view.row("Leaves: " + v.leaves(), () -> {
                view.remember();
                shrubPalette = index;
                shrubLeaves = true;
                view.rebuildEditor();
            });
            view.number("Pair " + (i + 1) + " weight", v.weight(), 0, 100,
                "Relative selection chance; success depends on free space.", value -> shrubVariant(index,
                    old -> new ShrubSettings.Palette(old.wood(), old.leaves(), (int) Math.round(value))),
                value -> "" + (int) Math.round(value),
                () -> shrubVariant(index, old -> new ShrubSettings.Palette(old.wood(), old.leaves(), 50)));
            view.row("Remove pair " + (i + 1), () -> {
                var q = brush();
                var values = new ArrayList<>(q.settings(ShrubSettings.class).variants());
                values.remove(index);
                brush(q.withSettings(q.settings(ShrubSettings.class).variants(values)));
                view.rebuildEditor();
            });
        }

        view.row("Add material pair", () -> {
            var q = brush();
            var values = new ArrayList<>(q.settings(ShrubSettings.class).variants());
            if (values.size() < 64) {
                values.add(new ShrubSettings.Palette("minecraft:oak_log", "minecraft:oak_leaves", 50));
                brush(q.withSettings(q.settings(ShrubSettings.class).variants(values)));
            }

            view.rebuildEditor();
        });

    }

}
