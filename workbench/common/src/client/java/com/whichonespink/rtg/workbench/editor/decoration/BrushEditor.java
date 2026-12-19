package com.whichonespink.rtg.workbench.editor.decoration;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowDeposits;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Coordinates common brush controls and delegates settings to the matching brush-family editor.
 *
 * <p>RecipeEditor owns the selected brush and accepts replacements in the current recipe.
 * This coordinator manages target selection, placement-filter navigation and shared material-picker
 * state. Family editors own their specialised controls and selections.</p>
 *
 * <p>An unsupported brush type is reported without replacing its saved data. Navigation resets
 * close active family selections when the brush context changes.</p>
 */
final class BrushEditor {

    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final PlacementFilterEditor placementFilterEditor;
    private final TreeBrushEditor treeBrushEditor;
    private final BrushMaterialPickerState materialPicker = new BrushMaterialPickerState();
    private final PatchBrushEditor patchBrushEditor;
    private final UnderwaterBrushEditor underwaterBrushEditor;
    private final IcebergBrushEditor icebergBrushEditor;
    private final SlabBoulderBrushEditor slabBoulderBrushEditor;
    private final PowderSnowBrushEditor powderSnowBrushEditor;
    private final FallenTreeBrushEditor fallenTreeBrushEditor;
    private final ShrubBrushEditor shrubBrushEditor;
    private boolean showPlacementFilters;

    BrushEditor(WorkbenchEditingSession session, RecipeEditorView view, RecipeEditor recipeEditor) {

        this.view = view;
        this.recipeEditor = recipeEditor;
        placementFilterEditor = new PlacementFilterEditor(session, view, recipeEditor);
        treeBrushEditor = new TreeBrushEditor(view, recipeEditor);
        patchBrushEditor = new PatchBrushEditor(session, view, recipeEditor, materialPicker);
        underwaterBrushEditor = new UnderwaterBrushEditor(view, recipeEditor, materialPicker);
        icebergBrushEditor = new IcebergBrushEditor(view, recipeEditor, materialPicker);
        powderSnowBrushEditor = new PowderSnowBrushEditor(view, recipeEditor);
        slabBoulderBrushEditor = new SlabBoulderBrushEditor(view, recipeEditor, materialPicker);
        fallenTreeBrushEditor = new FallenTreeBrushEditor(view, recipeEditor, materialPicker);
        shrubBrushEditor = new ShrubBrushEditor(view, recipeEditor, this::resetTreeSelection);
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    void resetTreeSelection() {

        treeBrushEditor.resetSelection();
    }

    void resetBrushNavigation() {

        resetVariants();
        closeVariantPicker();
        icebergBrushEditor.resetSelection();
        placementFilterEditor.resetNavigation();
    }

    void resetVariants() {

        shrubBrushEditor.resetSelection();
        resetTreeSelection();
    }

    void closeVariantPicker() {

        materialPicker.addingVariant = false;
    }

    void resetGroundNavigation() {

        placementFilterEditor.resetNavigation();
    }

    boolean addingVariant() {

        return materialPicker.addingVariant;
    }

    String route() {

        return treeBrushEditor.route() + "/" + placementFilterEditor.route()
            + "/filters:" + showPlacementFilters + "/shrub:" + shrubBrushEditor.route()
            + "/iceberg:" + icebergBrushEditor.route();
    }

    void build(Brush b) {

        BrushRegistry.Entry type = BrushRegistry.entry(b.type());
        String typeName = type == null ? b.type() : type.name();
        view.heading(b.name() + " (" + typeName + ")");
        view.row("Placement target: " + b.target().label, () -> {
            brush(brush().target(brush().target().next()));
            view.rebuildEditor();
        });
        view.inspectionLink(showPlacementFilters ? "Hide placement filters" : "Placement filters", () -> {
            view.remember();
            showPlacementFilters = !showPlacementFilters;
            placementFilterEditor.resetNavigation();
            view.rebuildEditor();
        });
        if (showPlacementFilters) {
            placementFilterEditor.build(b);
            return;
        }

        if (b.target() != BrushTarget.BIOME) {
            view.note(
                "Attempts choose painted bank positions in this biome. Lush: grass/moss/pale moss. Sandy: sand/red sand. Plants stay on target; crowns may overhang. Normal survival rules still apply.");
        }

        view.textInput("Brush name", b.name(), 80, null, v -> {
            if (!v.isBlank()) {
                brush(brush().rename(v));
            }
        });
        if (UnderwaterBrushes.TYPES.containsKey(b.type())) {
            underwaterBrushEditor.build(b);
            return;
        }

        if (b.type().equals("rtg:icebergs")) {
            icebergBrushEditor.build(b);
            return;
        }

        if (b.type().equals(PowderSnowDeposits.ID)) {
            powderSnowBrushEditor.build(b);
            return;
        }

        if (b.type().equals(SlabBoulders.ID)) {
            slabBoulderBrushEditor.build(b);
            return;
        }

        if (PatchBrushes.TYPES.containsKey(b.type())) {
            patchBrushEditor.build(b);
            return;
        }

        if (b.type().equals("rtg:trees") || b.type().equals("rtg:rockside_trees")) {
            if (b.type().equals("rtg:rockside_trees")) {
                view.note("Requires exposed natural stone or cobble within 8 blocks, above the planting level.");
            }

            treeBrushEditor.build(b);
            return;
        }

        if (b.type().equals("rtg:shrubs") || b.type().equals("rtg:rockside_shrubs")) {
            if (b.type().equals("rtg:rockside_shrubs")) {
                view.note("Requires exposed natural stone or cobble within 8 blocks, above the planting level.");
            }

            shrubBrushEditor.build(b);
            return;
        }

        if (b.type().equals("rtg:fallen_trees")) {
            fallenTreeBrushEditor.build(b);
            return;
        }

        view.note("No dedicated settings editor for this brush type. Its data is preserved: " + b.type());
    }

}
