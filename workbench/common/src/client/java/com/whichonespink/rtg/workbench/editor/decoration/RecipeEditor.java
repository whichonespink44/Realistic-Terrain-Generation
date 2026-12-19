package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowDeposits;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.region.RegionVariant;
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
    private boolean editingBase;
    private EditorVariant pendingCopy;
    private boolean editingBrush, brushPicker, copyRecipe;

    public RecipeEditor(WorkbenchEditingSession session, RecipeEditorView view) {

        this.session = session;
        this.view = view;
        brushEditor = new BrushEditor(session, view, this);
    }

    public void resetNavigation() {

        brushId = null;
        editingBase = false;
        pendingCopy = null;
        editingBrush = false;
        brushPicker = false;
        brushEditor.resetBrushNavigation();
        copyRecipe = false;
    }

    public void resetGroundNavigation() {

        brushEditor.resetGroundNavigation();
    }

    public String selectionRoute() {

        if (session.draft() == null) {
            return "";
        }

        return variant().id() + "/" + editingBase + "/" + brushId + "/" + copyRecipe
            + "/" + brushEditor.addingVariant() + "/" + editingBrush + "/" + brushPicker;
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

    private record EditorVariant(String name, List<Brush> brushes) {

    }

    private List<EditorVariant> variants(String biome) {

        var entries = new ArrayList<EditorVariant>();
        var draft = session.draft();
        var content = draft.decorations().recipe(biome);
        for (var definition : draft.regions().variants(biome)) {
            entries.add(new EditorVariant(definition.name(),
                content.brushesFor(definition.id())));
        }

        return entries;
    }

    private RegionVariant variant() {

        return session.selectedVariant(BiomeIds.canonical(view.selectedBiome()));
    }

    private boolean inherited() {

        var saved = recipe().savedVariant(variant().id());
        return saved == null || saved.inherit();
    }

    private List<Brush> brushes() {

        return editingBase ? recipe().brushes() : recipe().brushesFor(variant().id());
    }

    private BiomeRecipe withBrushes(List<Brush> brushes) {

        if (editingBase || inherited()) {
            return recipe().brushes(brushes);
        }

        return recipe().save(new DecorationVariant(variant().id(), brushes));
    }

    private void openVariants() {

        view.select(WorkbenchSection.REGIONS);
    }

    private void switchTarget() {

        editingBase = !editingBase;
        brushId = null;
        recipeList();
    }

    private final class CopyAction implements Runnable {

        private final EditorVariant source;

        private CopyAction(EditorVariant source) {

            this.source = source;
        }

        @Override
        public void run() {

            pendingCopy = source;
            if (brushes().isEmpty()) {
                confirmCopy();
            }
            else {
                view.rebuildEditor();
            }
        }
    }

    private void cancelCopy() {

        pendingCopy = null;
        recipeList();
    }

    private void confirmCopy() {

        recipe(withBrushes(pendingCopy.brushes()));
        pendingCopy = null;
        brushId = null;
        recipeList();
    }

    private void buildCopy() {

        view.heading("Copy all brushes");
        view.note("The current editing target receives the brushes. Shared biome policies are retained.");
        if (pendingCopy != null) {
            view.note("Replace the current brushes with " + pendingCopy.name() + "?");
            view.row("Confirm replace brushes", this::confirmCopy);
            view.row("Cancel copy", this::cancelCopy);
            return;
        }

        var biomes = new TreeSet<String>();
        for (String id : BiomeRelationships.defaults().group("catalogue")) {
            biomes.add(BiomeIds.canonical(id));
        }

        biomes.addAll(session.draft().decorations().biomes().keySet());
        biomes.addAll(session.draft().regions().biomes().keySet());
        for (String biome : biomes) {
            for (var entry : variants(BiomeIds.canonical(biome))) {
                view.row(WorkbenchScreen.name(biome.replace("minecraft:", "")) + " / " + entry.name(),
                    new CopyAction(entry));
            }
        }
    }

    public Brush brush() {

        return brushes().stream().filter(b -> b.id().equals(brushId)).findFirst().orElse(null);
    }

    public void brush(Brush value) {

        var list = new ArrayList<>(brushes());
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(value.id())) {
                list.set(i, value);
            }
        }

        recipe(withBrushes(list));
    }

    private void addBrush(Brush b) {

        var list = new ArrayList<>(brushes());
        if (list.size() >= 64) {
            return;
        }

        list.add(b);
        recipe(withBrushes(list));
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
        pendingCopy = null;
        brushEditor.resetBrushNavigation();
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    private void recipeSidebar() {

        boolean subpage = editingBrush || brushPicker || copyRecipe;
        if (subpage) {
            view.recipeAction("< Recipe", true, this::recipeList);
        }

        view.recipeAction("Variants", true, this::openVariants);
        view.recipeAction("Add brush", brushes().size() < 64, () -> {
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
        int index = selected == null ? -1 : brushes().indexOf(selected);
        if (!editingBrush) {
            view.recipeAction("Configure", selected != null, () -> {
                view.remember();
                editingBrush = true;
                view.resetRecipeScroll();
                view.rebuildEditor();
            });
        }

        view.recipeAction("Move up", index > 0, () -> moveBrush(-1));
        view.recipeAction("Move down", index >= 0 && index < brushes().size() - 1, () -> moveBrush(1));
        view.recipeAction(selected != null && selected.enabled() ? "Disable brush" : "Enable brush", selected != null,
            () -> {
                brush(brush().enabled(!brush().enabled()));
                view.rebuildEditor();
            });
        view.recipeAction("Duplicate", selected != null && brushes().size() < 64, () -> {
            var list = new ArrayList<>(brushes());
            var copy = brush().duplicate();
            list.add(copy);
            recipe(withBrushes(list));
            view.remember();
            brushEditor.resetBrushNavigation();
            brushId = copy.id();
            view.rebuildEditor();
        });
        view.recipeAction("Remove brush", selected != null, () -> {
            view.remember();
            recipe(withBrushes(brushes().stream().filter(v -> !v.id().equals(brushId)).toList()));
            brushId = null;
            recipeList();
        });
        if (editingBrush) {
            view.recipeAction("Restore settings",
                selected != null && (selected.type().equals("rtg:rockside_trees") || selected.type().equals(
                    "rtg:rockside_shrubs") || UnderwaterBrushes.TYPES.containsKey(
                    selected.type()) || selected.type().equals(
                    "rtg:icebergs") || selected.type().equals(SlabBoulders.ID) || selected.type().equals(
                    PowderSnowDeposits.ID) || selected.type().equals(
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
                    else if (q.type().equals(PowderSnowDeposits.ID)) {
                        d = PowderSnowDeposits.create();
                    }
                    else if (q.type().equals(SlabBoulders.ID)) {
                        d = SlabBoulders.create();
                    }
                    else if (PatchBrushes.TYPES.containsKey(q.type())) {
                        d = PatchBrushes.create(q.type());
                    }
                    else if ((q.type().equals("rtg:trees") || q.type().equals("rtg:rockside_trees"))) {
                        d = TreePlacement.create();
                    }
                    else if ((q.type().equals("rtg:shrubs") || q.type().equals("rtg:rockside_shrubs"))) {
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
            view.recipeAction("Copy brushes", true, () -> {
                view.remember();
                copyRecipe = true;
                view.resetRecipeScroll();
                view.rebuildEditor();
            });
            view.recipeAction("Enable all", !brushes().isEmpty(), this::enableAll);
            view.recipeAction("Disable all", !brushes().isEmpty(), this::disableAll);
            view.recipeAction("Inherited", true, () -> view.select(WorkbenchSection.INHERITED));
        }
    }

    private void addPowderSnow() {

        addBrush(PowderSnowDeposits.create());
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
        for (Brush brush : brushes()) {
            brushes.add(brush.enabled(enabled));
        }

        recipe(withBrushes(brushes));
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
            view.row("Powder Snow Deposits", this::addPowderSnow);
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
            buildCopy();
            return;
        }

        var b = brush();
        if (!editingBrush || b == null) {
            if (inherited()) {
                view.note(
                    variant().name() + " inherits these brushes. Override in Regional variants to edit separately.");
            }
            else {
                view.row(editingBase ? "Edit " + variant().name() : "Edit biome base", this::switchTarget);
            }

            if (editingBase || inherited()) {
                view.heading("Biome base");
                view.note("Changes affect every variant inheriting these brushes.");
            }
            else {
                view.heading("Override: " + variant().name());
            }

            view.heading("Generation order");
            view.row("RTG brushes: " + (recipe().vanillaFirst() ? "After" : "Before") + " vanilla vegetation",
                this::toggleVanillaFirst);
            view.note("Earlier brushes place first. Surface painting always runs before vegetation.");

            int i = 0;
            for (var entry : brushes()) {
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

            if (brushes().isEmpty()) {
                view.note(
                    "No RTG brushes in this recipe yet. Inherited features keep their existing behaviour until you change them.");
            }

            return;
        }

        brushEditor.build(b);
    }

    private void moveBrush(int direction) {

        var list = new ArrayList<>(brushes());
        int from = list.indexOf(brush()), to = from + direction;
        if (from >= 0 && to >= 0 && to < list.size()) {
            Collections.swap(list, from, to);
            recipe(withBrushes(list));
        }

        view.rebuildEditor();
    }

}
