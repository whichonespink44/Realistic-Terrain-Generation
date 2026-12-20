package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.function.UnaryOperator;

import net.minecraft.core.registries.BuiltInRegistries;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.settings.RootedTreeSettings;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.BetulaPubescensSettings;
import com.whichonespink.rtg.decoration.feature.tree.species.dracaena.DracaenaCinnabariPlacement;

/**
 * Edits tree distribution and weighted tree variants within the selected brush.
 *
 * <p>Each variant combines a tree type, dimensions, materials and any supported species settings.
 * RecipeEditor supplies the current brush when callbacks run, so a control changes its own field
 * without restoring an earlier draft.</p>
 *
 * <p>Tree, palette and material selections stay here as temporary picker state. These controls
 * author TreeBrushSettings and don't generate trees.</p>
 */
final class TreeBrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private int treeMaterialPicker;
    private String treeMaterialSearch = "";
    private int treeVariant = -1;
    private boolean treePicker, treePalettePicker;
    private String pickerBrush, pickerBiome;

    TreeBrushEditor(RecipeEditorView view, RecipeEditor recipeEditor) {

        this.view = view;
        this.recipeEditor = recipeEditor;
    }

    void resetSelection() {

        treeVariant = -1;
        treePicker = false;
        treePalettePicker = false;
        treeMaterialPicker = 0;
    }

    String route() {

        return treeVariant + "/" + treePicker + "/" + treePalettePicker + "/" + treeMaterialPicker;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    @FunctionalInterface
    private interface RootEdit {

        RootedTreeSettings apply(RootedTreeSettings settings, int value);
    }

    private void rootNumber(String label, RootEdit edit, int value, int max, int reset) {

        view.number(label, value, 1, max, "Independent generator input; roots follow the original geometry.",
            input -> treeVariant(old -> old.roots(edit.apply(old.roots(), (int) Math.round(input)))),
            input -> Integer.toString((int) Math.round(input)),
            () -> treeVariant(old -> old.roots(edit.apply(old.roots(), reset))));
    }

    @FunctionalInterface
    private interface BirchEdit {

        BetulaPubescensSettings apply(BetulaPubescensSettings settings, double value);
    }

    private void birchNumber(String label, BirchEdit edit, double value, double max, double reset,
                             String help, boolean fractional) {

        view.number(label, value, 0, max, help,
            input -> treeVariant(old -> old.slender(edit.apply(old.slender(), input))),
            input -> fractional ? String.format(Locale.ROOT, "%.2f", input) : Integer.toString((int) Math.round(input)),
            () -> treeVariant(old -> old.slender(edit.apply(old.slender(), reset))));
    }

    private void treeVariant(UnaryOperator<TreeBrushSettings.Variant> change) {

        var q = brush();
        var variants = new ArrayList<>(q.settings(TreeBrushSettings.class).variants());
        variants.set(treeVariant, change.apply(variants.get(treeVariant)));
        brush(q.withSettings(q.settings(TreeBrushSettings.class).variants(variants)));
    }

    private void socotraSiteChance(double percent) {

        var current = brush();
        brush(current.distribution(new BrushDistribution(percent / 6400,
            current.patchScale(), current.patchStrength())));
    }

    private String socotraSiteLabel(double percent) {

        return String.format(Locale.ROOT, "%.2f%%", percent);
    }

    private void resetSocotraSiteChance() {

        socotraSiteChance(19.2);
    }

    private void openTreePicker() {

        treePicker = true;
        pickerBrush = brush().id();
        pickerBiome = view.selectedBiome();
        var variants = brush().settings(TreeBrushSettings.class).variants();
        TreeBrushSettings.Variant selected = treeVariant < 0 ? null : variants.get(treeVariant);
        view.openTreeCatalogue(selected, this::chooseTree, this::cancelTreePicker);
    }

    private void cancelTreePicker() {

        treePicker = false;
    }

    private boolean chooseTree(TreeBrushSettings.Variant chosen) {

        var current = brush();
        if (!treePicker || current == null || !current.id().equals(pickerBrush)
            || !view.selectedBiome().equals(pickerBiome)) {
            return false;
        }

        var settings = current.settings(TreeBrushSettings.class);
        var variants = new ArrayList<>(settings.variants());
        if (treeVariant < 0) {
            if (variants.size() >= 64) {
                return false;
            }

            variants.add(chosen);
            treeVariant = variants.size() - 1;
        }
        else {
            if (treeVariant >= variants.size()) {
                return false;
            }

            var old = variants.get(treeVariant);
            variants.set(treeVariant, chosen.weight(old.weight()));
        }

        brush(current.withSettings(settings.variants(variants)));
        treePicker = false;
        return true;
    }

    void build(Brush b) {

        var settings = b.settings(TreeBrushSettings.class);
        if (treePicker) {
            view.note("Choose a tree in the nursery catalogue.");
            return;
        }

        if (treeVariant >= 0 && treeVariant < settings.variants().size()) {
            var v = settings.variants().get(treeVariant);
            var tree = v.generator();
            if (treeMaterialPicker != 0) {
                view.row("< Variant settings", () -> {
                    view.remember();
                    treeMaterialPicker = 0;
                    view.rebuildEditor();
                });
                view.row("Use palette default", () -> {
                    view.remember();
                    treeVariant(old -> old.materials(treeMaterialPicker == 1 ? null : old.woodBlock(),
                        treeMaterialPicker == 2 ? null : old.foliageBlock()));
                    treeMaterialPicker = 0;
                    view.rebuildEditor();
                });
                var search = view.textInput("Search blocks", treeMaterialSearch, 128, "Search name or mod:block_id",
                    value -> treeMaterialSearch = value);
                view.row("Search blocks", view::rebuildEditor);
                String query = treeMaterialSearch.trim().toLowerCase(Locale.ROOT);
                view.note(
                    "Choose logs/wood and leaves for normal trees. Non-log trunks may not support leaf survival. Air, fluids and block entities cannot be used.");
                for (var id : BuiltInRegistries.BLOCK.keySet().stream().filter(
                    id -> id.toString().contains(query) || BuiltInRegistries.BLOCK.getValue(
                        id).getName().getString().toLowerCase(Locale.ROOT).contains(query)).sorted(
                    Comparator.comparing(Object::toString)).toList()) {
                    var block = BuiltInRegistries.BLOCK.getValue(id);
                    var state = block.defaultBlockState();
                    if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
                        continue;
                    }

                    view.row(block.getName().getString() + " (" + id + ")", () -> {
                        view.remember();
                        treeVariant(old -> old.materials(treeMaterialPicker == 1 ? id.toString() : old.woodBlock(),
                            treeMaterialPicker == 2 ? id.toString() : old.foliageBlock()));
                        treeMaterialPicker = 0;
                        view.rebuildEditor();
                    });
                }

                return;
            }

            if (treePalettePicker) {
                view.row("< Variant settings", () -> {
                    view.remember();
                    treePalettePicker = false;
                    treeMaterialPicker = 0;
                    view.rebuildEditor();
                });
                for (var palette : TreePalette.forTree(tree)) {
                    view.row(palette.label(), () -> {
                        view.remember();
                        treeVariant(old -> old.palette(palette.id()));
                        treePalettePicker = false;
                        treeMaterialPicker = 0;
                        view.rebuildEditor();
                    });
                }

                return;
            }

            view.inspectionLink("< Tree variants", () -> {
                view.remember();
                treeVariant = -1;
                view.rebuildEditor();
            });
            view.row(TreeNames.label(tree), () -> {
                view.remember();
                openTreePicker();
            });
            view.row("Palette: " + v.palette(), () -> {
                view.remember();
                treePalettePicker = true;
                view.rebuildEditor();
            });
            if (!tree.nativeFeature()) {
                view.row("Wood block: " + (v.woodBlock() == null ? "Palette default" : v.woodBlock()), () -> {
                    view.remember();
                    treeMaterialPicker = 1;
                    treeMaterialSearch = "";
                    view.rebuildEditor();
                });
                if (tree.hasFoliage()) {
                    view.row("Leaves block: " + (v.foliageBlock() == null ? "Palette default" : v.foliageBlock()),
                        () -> {
                            view.remember();
                            treeMaterialPicker = 2;
                            treeMaterialSearch = "";
                            view.rebuildEditor();
                        });
                }
            }

            view.number("Selection weight", v.weight(), 0, 100,
                "Relative choice per attempt; larger trees can fail more often.",
                value -> treeVariant(old -> old.weight(value)), value -> "" + (int) Math.round(value),
                () -> treeVariant(old -> old.weight(50)));
            boolean fixed = tree.nativeFeature() || tree == TreeType.SALIX_MYRTILLOIDES;
            if (tree.nativeFeature()) {
                view.note(
                    "The registered vanilla feature owns size, materials, foliage and decorators; RTG controls attempts, weight, spacing and ground filters.");
            }

            if (!fixed) {
                int minimumSize = tree.rootedOptions() ? 5 : 7;
                int maximumSize = 48;
                if (tree.mushroom()) {
                    minimumSize = 3;
                    maximumSize = 16;
                }

                view.number("Minimum size", v.minHeight(), minimumSize, maximumSize,
                    "Generator size input; some crowns extend beyond this height.",
                    value -> treeVariant(old -> old.minHeight(value)), value -> "" + (int) Math.round(value),
                    () -> treeVariant(
                        old -> old.minHeight(tree.rootedOptions() && old.roots() != null ? 5 : tree.min)));
                view.number("Maximum size", v.maxHeight(), minimumSize, maximumSize,
                    "Tree is never cut off to enforce this input.", value -> treeVariant(old -> old.maxHeight(value)),
                    value -> "" + (int) Math.round(value),
                    () -> treeVariant(
                        old -> old.maxHeight(tree.rootedOptions() && old.roots() != null ? 8 : tree.max)));
                if (!tree.mushroom() && (!tree.rootedOptions() || v.roots() == null)) {
                    view.number("Trunk proportion", v.trunkShare(), .2, tree.maxTrunkShare(),
                        "Same shape control as the Nursery. Rooted designs use this for root spread.",
                        value -> treeVariant(old -> old.trunkShare(value)),
                        value -> String.format(Locale.ROOT, "%.2f", value),
                        () -> treeVariant(old -> old.trunkShare(tree.defaultTrunkShare)));
                }
            }

            if (tree.rootedOptions()) {
                view.row(v.roots() == null ? "Independent root settings: OFF" : "Independent root settings: ON", () -> {
                    treeVariant(old -> old.roots(old.roots() == null ? RootedTreeSettings.defaults() : null));
                    view.rebuildEditor();
                });
                if (v.roots() != null) {
                    view.note(
                        "Root height controls the low spreading base; size controls crown elevation. Old Dark Forest roots: 2-3; branch length: 5; size: 5-8.");
                    rootNumber("Minimum root height", RootedTreeSettings::minRootHeight,
                        v.roots().minRootHeight(), 8, 2);
                    rootNumber("Maximum root height", RootedTreeSettings::maxRootHeight,
                        v.roots().maxRootHeight(), 8, 3);
                    rootNumber("Branch length", RootedTreeSettings::branchLength,
                        v.roots().branchLength(), 20, 5);
                }
            }

            if (tree.slenderOptions()) {
                var defaults = BetulaPubescensSettings.defaults();
                birchNumber("Foliage amount", BetulaPubescensSettings::foliageAmount, v.slender().foliageAmount(),
                    2, defaults.foliageAmount(), "Multiplier: 1 preserves the original foliage; 0 removes leaves.",
                    true);
                birchNumber("Taper length", BetulaPubescensSettings::taperLength, v.slender().taperLength(),
                    8, defaults.taperLength(),
                    "Sparse fringe below the crown, in blocks; clear walking space is retained.", false);
                birchNumber("Branch frequency", BetulaPubescensSettings::branchFrequency, v.slender().branchFrequency(),
                    2, defaults.branchFrequency(),
                    "Multiplier: 1 preserves the original branches; 0 removes side branches.", true);

                if (tree == TreeType.SLENDER_BIRCH_LEANING_LEAFIER) {
                    birchNumber("Lean amount", BetulaPubescensSettings::leanAmount, v.slender().leanAmount(),
                        4, defaults.leanAmount(),
                        "Horizontal trunk offsets; 2 preserves the original leaning tree.", false);
                }
            }

            if (tree == TreeType.SALIX_MYRTILLOIDES) {
                view.note("Fixed-size willow; requires suitable water nearby. The brush does not create water.");
            }

            if (tree.ceiba() || tree == TreeType.RHIZOPHORA_MUCRONATA) {
                view.note(
                    "Size controls branch-start elevation; crowns extend above it. Trunk proportion controls roots.");
            }

            if (tree == TreeType.PINUS_MONTICOLA) {
                view.note("Mountain pine can grow roughly 2-4 times its size input.");
            }

            if (tree == TreeType.COCOS_NUCIFERA) {
                view.note("Size controls curved trunk length; fronds retain their fixed design.");
            }

            if (!tree.nativeFeature() && tree.hasFoliage()) {
                view.row(v.leaves() ? "Leaves: ON" : "Leaves: OFF", () -> {
                    treeVariant(old -> old.leaves(!old.leaves()));
                    view.rebuildEditor();
                });
            }

            view.row("Duplicate variant", () -> {
                view.remember();
                var q = brush();
                var variants = new ArrayList<>(q.settings(TreeBrushSettings.class).variants());
                if (variants.size() < 64) {
                    variants.add(variants.get(treeVariant));
                    brush(q.withSettings(q.settings(TreeBrushSettings.class).variants(variants)));
                    treeVariant = variants.size() - 1;
                }

                view.rebuildEditor();
            });
            view.row("Remove variant", () -> {
                view.remember();
                var q = brush();
                var variants = new ArrayList<>(q.settings(TreeBrushSettings.class).variants());
                variants.remove(treeVariant);
                brush(q.withSettings(q.settings(TreeBrushSettings.class).variants(variants)));
                treeVariant = -1;
                view.rebuildEditor();
            });
            return;
        }

        view.note(
            "Nursery generators with shared weighted attempts. Tree origins stay in the selected biome; crowns can overhang its boundary.");
        view.row("Add tree variant", () -> {
            view.remember();
            treeVariant = -1;
            openTreePicker();
        });
        for (int i = 0; i < settings.variants().size(); i++) {
            int index = i;
            var v = settings.variants().get(i);
            view.inspectionLink((i + 1) + ". " + TreeNames.label(v.generator()), () -> {
                view.remember();
                treeVariant = index;
                view.rebuildEditor();
            });
            view.note(v.palette() + " / weight " + v.weight());
        }

        if (DracaenaCinnabariPlacement.handles(b)) {
            view.number("Socotra site chance (%)", Math.min(100, b.attempts() * 6400), 0, 100,
                "Chance per 128-block site cell before terrain checks. Each brush has independent sites; not a per-island limit.",
                this::socotraSiteChance, this::socotraSiteLabel, this::resetSocotraSiteChance);
        }
        else {
            view.number("Attempts / chunk", b.attempts(), 0, 32,
                "Shared attempts across all variants; unsuccessful attempts do not reroll.", value -> {
                    var q = brush();
                    brush(q.distribution(new BrushDistribution(value, q.patchScale(), q.patchStrength())));
                }, value -> String.format(Locale.ROOT, "%.2f", value), () -> {
                    var q = brush();
                    brush(q.distribution(new BrushDistribution(8, q.patchScale(), q.patchStrength())));
                });
        }

        view.number("Minimum trunk clearance", settings.spacing(), 0, 12,
            "Horizontal clearance from nearby low wood/root blocks. Cliffs and occupied ground can reject an attempt.",
            value -> {
                var q = brush();
                brush(q.withSettings(
                    new TreeBrushSettings((int) Math.round(value), q.settings(TreeBrushSettings.class).variants())));
            }, value -> "" + (int) Math.round(value), () -> {
                var q = brush();
                brush(q.withSettings(new TreeBrushSettings(4, q.settings(TreeBrushSettings.class).variants())));
            });
        view.number("Patch scale", b.patchScale(), 8, 512,
            "OpenSimplex2S scale in blocks, not an exact patch diameter.",
            value -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), value, q.patchStrength())));
            }, value -> "" + (int) value, () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), 80, q.patchStrength())));
            });
        view.number("Patch strength", b.patchStrength(), 0, 1,
            "0: uniform attempts. 1: noise-filtered patches and clearings.", value -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), value)));
            }, value -> String.format(Locale.ROOT, "%.2f", value), () -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), .5)));
            });
    }

}
