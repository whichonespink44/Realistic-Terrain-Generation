package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Manages the selected biome's ordered brush recipe and the brush being edited.
 *
 * <p>It adds, copies, reorders and removes brushes, then delegates individual brush controls to
 * BrushEditor. Selection follows the brush ID rather than its position in the recipe, so reordering
 * doesn't change which brush receives an edit.</p>
 *
 * <p>Updates replace the matching brush in the current draft. Picker state and editor navigation
 * are separate from the saved recipe.</p>
 */
public final class RecipeEditor {

    private final WorkbenchEditingSession session;
    private final RecipeEditorView view;
    private final BrushEditor brushEditor;
    private String brushId;
    private boolean editingBrush, brushPicker, copyRecipe;

    public RecipeEditor(WorkbenchEditingSession session, RecipeEditorView view) {

        this.session = session;
        this.view = view;
        brushEditor = new BrushEditor(session, view, this);
    }

    public void resetNavigation() {

        brushId = null;
        editingBrush = false;
        brushPicker = false;
        brushEditor.resetBrushNavigation();
        copyRecipe = false;
    }

    public void resetGroundNavigation() {

        brushEditor.resetGroundNavigation();
    }

    public String selectionRoute() {

        return brushId + "/" + copyRecipe + "/" + brushEditor.addingVariant() + "/" + editingBrush + "/" + brushPicker;
    }

    public String brushRoute() {

        return brushEditor.route();
    }

    private BiomeRecipe recipe() {

        return session.draft().decorations().recipe(BiomeIds.canonical(view.selectedBiome()));
    }

    private void recipe(BiomeRecipe value) {

        session.edit(session.draft().withDecorations(
            session.draft().decorations().with(BiomeIds.canonical(view.selectedBiome()), value)));
    }

    public Brush brush() {

        return recipe().brushes().stream().filter(b -> b.id().equals(brushId)).findFirst().orElse(null);
    }

    public void brush(Brush value) {

        var list = new ArrayList<>(recipe().brushes());
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(value.id())) {
                list.set(i, value);
            }
        }

        recipe(recipe().brushes(list));
    }

    private void addBrush(Brush b) {

        var list = new ArrayList<>(recipe().brushes());
        if (list.size() >= 64) {
            return;
        }

        list.add(b);
        recipe(recipe().brushes(list));
        view.remember();
        brushEditor.resetBrushNavigation();
        brushId = b.id();
        editingBrush = true;
        brushPicker = false;
        view.rebuildEditor();
    }

    private void recipeList() {

        view.remember();
        editingBrush = false;
        brushPicker = false;
        copyRecipe = false;
        brushEditor.resetBrushNavigation();
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    private void recipeSidebar() {

        boolean subpage = editingBrush || brushPicker || copyRecipe;
        if (subpage) {
            view.recipeAction("< Recipe", true, this::recipeList);
        }

        view.recipeAction("Add brush", recipe().brushes().size() < 64, () -> {
            view.remember();
            brushEditor.resetBrushNavigation();
            brushPicker = true;
            editingBrush = false;
            copyRecipe = false;
            view.resetRecipeScroll();
            view.rebuildEditor();
        });
        if (brushPicker || copyRecipe) {
            return;
        }

        var selected = brush();
        int index = selected == null ? -1 : recipe().brushes().indexOf(selected);
        if (!editingBrush) {
            view.recipeAction("Configure", selected != null, () -> {
                view.remember();
                editingBrush = true;
                view.resetRecipeScroll();
                view.rebuildEditor();
            });
        }

        view.recipeAction("Move up", index > 0, () -> moveBrush(-1));
        view.recipeAction("Move down", index >= 0 && index < recipe().brushes().size() - 1, () -> moveBrush(1));
        view.recipeAction(selected != null && selected.enabled() ? "Disable brush" : "Enable brush", selected != null,
            () -> {
                brush(brush().enabled(!brush().enabled()));
                view.rebuildEditor();
            });
        view.recipeAction("Duplicate", selected != null && recipe().brushes().size() < 64, () -> {
            var list = new ArrayList<>(recipe().brushes());
            var copy = brush().duplicate();
            list.add(copy);
            recipe(recipe().brushes(list));
            view.remember();
            brushEditor.resetBrushNavigation();
            brushId = copy.id();
            view.rebuildEditor();
        });
        view.recipeAction("Remove brush", selected != null, () -> {
            view.remember();
            recipe(recipe().brushes(recipe().brushes().stream().filter(v -> !v.id().equals(brushId)).toList()));
            brushId = null;
            recipeList();
        });
        if (editingBrush) {
            view.recipeAction("Restore settings",
                selected != null && (UnderwaterBrushes.TYPES.containsKey(selected.type()) || selected.type().equals(
                    "rtg:icebergs") || selected.type().equals(SlabBoulders.ID) || selected.type().equals(
                    "rtg:shrubs") || selected.type().equals("rtg:fallen_trees") || selected.type().equals(
                    "rtg:trees") || PatchBrushes.TYPES.containsKey(selected.type())), () -> {
                    view.remember();
                    var q = brush();
                    Brush d;
                    if (UnderwaterBrushes.TYPES.containsKey(q.type())) {
                        d = UnderwaterBrushes.create(q.type());
                    }
                    else if (q.type().equals("rtg:icebergs")) {
                        d = IcebergSettings.brush();
                    }
                    else if (q.type().equals(SlabBoulders.ID)) {
                        d = SlabBoulders.create();
                    }
                    else if (PatchBrushes.TYPES.containsKey(q.type())) {
                        d = PatchBrushes.create(q.type());
                    }
                    else if (q.type().equals("rtg:trees")) {
                        d = TreePlacement.create();
                    }
                    else if (q.type().equals("rtg:shrubs")) {
                        d = Shrubs.create();
                    }
                    else {
                        d = FallenTrees.create();
                    }

                    brush(new Brush(q.id(), q.name(), q.type(), q.enabled(), d.distribution(),
                        d.settings()).target(q.target()).filters(q.distribution().filters()));
                    brushEditor.resetBrushNavigation();
                    view.rebuildEditor();
                });
        }
        else {
            view.recipeAction("Copy recipe", true, () -> {
                view.remember();
                copyRecipe = true;
                view.resetRecipeScroll();
                view.rebuildEditor();
            });
            view.recipeAction("Enable all", !recipe().brushes().isEmpty(), this::enableAll);
            view.recipeAction("Disable all", !recipe().brushes().isEmpty(), this::disableAll);
            view.recipeAction("Inherited", true, () -> view.select(WorkbenchSection.INHERITED));
        }
    }

    private void addEmptyTreeBrush() {

        Brush brush = TreePlacement.create();
        addBrush(brush.withSettings(brush.settings(TreeBrushSettings.class).variants(List.of())));
    }

    private void enableAll() {

        setAllEnabled(true);
    }

    private void disableAll() {

        setAllEnabled(false);
    }

    private void setAllEnabled(boolean enabled) {

        view.remember();
        List<Brush> brushes = new ArrayList<>();
        for (Brush brush : recipe().brushes()) {
            brushes.add(brush.enabled(enabled));
        }

        recipe(recipe().brushes(brushes));
        view.rebuildEditor();
    }

    private void toggleVanillaFirst() {

        recipe(recipe().vanillaFirst(!recipe().vanillaFirst()));
        view.rebuildEditor();
    }

    public void build() {

        recipeSidebar();
        if (brushPicker) {
            view.heading("Add brush");
            view.note("Choose a brush to add to this biome's recipe.");
            view.heading("Land and vegetation");
            view.row("Trees", this::addEmptyTreeBrush);
            view.row("Fallen Trees", () -> addBrush(FallenTrees.create()));
            view.row("Shrubs", () -> addBrush(Shrubs.create()));
            view.row("Slab Boulders", () -> addBrush(SlabBoulders.create()));
            for (var entry : PatchBrushes.TYPES.entrySet()) {
                view.row(entry.getValue(), () -> addBrush(PatchBrushes.create(entry.getKey())));
            }

            view.heading("Underwater and ice");
            for (var entry : UnderwaterBrushes.TYPES.entrySet()) {
                view.row(entry.getValue(), () -> addBrush(UnderwaterBrushes.create(entry.getKey())));
            }

            view.row("Icebergs", () -> addBrush(IcebergSettings.brush()));
            return;
        }

        if (copyRecipe) {
            view.heading("Copy recipe from biome");
            view.note("Copies brushes and inherited-feature exclusions. Terrain and colours are not copied.");
            for (String id : BiomeRelationships.defaults().group("catalogue").stream().sorted().toList()) {
                if (!id.equals(view.selectedBiome())) {
                    view.row(WorkbenchScreen.name(id), () -> {
                        recipe(
                            session.draft().decorations().recipe(
                                BiomeIds.canonical(id)));
                        copyRecipe = false;
                        brushId = null;
                        brushEditor.resetBrushNavigation();
                        view.rebuildEditor();
                    });
                }
            }

            return;
        }

        var b = brush();
        if (!editingBrush || b == null) {
            view.heading("Generation order");
            view.row("RTG brushes: " + (recipe().vanillaFirst() ? "After" : "Before") + " vanilla vegetation",
                this::toggleVanillaFirst);
            view.note("Earlier brushes place first. Surface painting always runs before vegetation.");

            int i = 0;
            for (var entry : recipe().brushes()) {
                view.selectableRow((++i) + ". " + (entry.enabled() ? "[ON] " : "[OFF] ") + entry.name(),
                    entry.name(), () -> entry.id().equals(brushId), () -> {
                        view.remember();
                        brushId = entry.id();
                        brushEditor.resetBrushNavigation();
                        view.rebuildEditor();
                    });
                if (entry.type().equals("rtg:icebergs")) {
                    view.note("Regional placement / "
                        + Math.round(entry.settings(IcebergSettings.class).siteChance() * 100) + "% site occupancy");
                }
                else {
                    view.note(entry.attempts() + " attempts/chunk");
                }
            }

            if (recipe().brushes().isEmpty()) {
                view.note(
                    "No RTG brushes in this recipe yet. Inherited features keep their existing behaviour until you change them.");
            }

            return;
        }

        brushEditor.build(b);
    }

    private void moveBrush(int direction) {

        var list = new ArrayList<>(recipe().brushes());
        int from = list.indexOf(brush()), to = from + direction;
        if (from >= 0 && to >= 0 && to < list.size()) {
            Collections.swap(list, from, to);
            recipe(recipe().brushes(list));
        }

        view.rebuildEditor();
    }

}
