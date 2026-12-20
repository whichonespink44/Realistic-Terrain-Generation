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
import com.whichonespink.rtg.workbench.editor.CopySelection;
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
    private String query = "";
    private EditorVariant pendingCopy;
    private CopySelection selection;
    private boolean editingBrush, brushPicker, copyRecipe;

    public RecipeEditor(WorkbenchEditingSession session, RecipeEditorView view) {

        this.session = session;
        this.view = view;
        brushEditor = new BrushEditor(session, view, this);
    }

    public void resetNavigation() {

        brushId = null;
        query = "";
        pendingCopy = null;
        editingBrush = false;
        brushPicker = false;
        brushEditor.resetBrushNavigation();
        copyRecipe = false;
    }

    public void resetGroundNavigation() {

        brushEditor.resetGroundNavigation();
    }

    public String inspector() {

        if (brushId == null) {
            return "";
        }

        return (editingBrush ? "edit/" : "list/") + brushId;
    }

    public void restoreInspector(String value) {

        if (value.startsWith("edit/") || value.startsWith("list/")) {
            brushId = value.substring(5);
            if (brush() == null) {
                brushId = null;
            }
            else {
                editingBrush = value.startsWith("edit/");
            }
        }
    }

    public String selectionRoute() {

        if (session.draft() == null) {
            return "";
        }

        return variant().id() + "/" + editingBase() + "/" + brushId + "/" + copyRecipe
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

        return editingBase() ? recipe().brushes() : recipe().brushesFor(variant().id());
    }

    private BiomeRecipe withBrushes(List<Brush> brushes) {

        if (editingBase()) {
            return recipe().brushes(brushes);
        }

        if (inherited()) {
            throw new IllegalStateException("Override the entire recipe before editing variant brushes.");
        }

        return recipe().save(new DecorationVariant(variant().id(), brushes));
    }

    private void openVariants() {

        view.select(WorkbenchSection.REGIONS);
    }

    private String biome() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    private boolean editingBase() {

        return !session.surfaceVariant(biome());
    }

    private boolean readOnly() {

        return !editingBase() && inherited();
    }

    private void selectTarget(String id) {

        view.remember();
        if (id.isEmpty() || id.equals(variant().id())) {
            session.surfaceVariant(biome(), !id.isEmpty());
        }
        else {
            session.chooseVariant(biome(), id);
        }

        resetNavigation();
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    private void toggleInheritance() {

        recipe(recipe().inherit(variant().id(), !inherited()));
        resetNavigation();
        view.rebuildEditor();
    }

    private void filter(String value) {

        query = value;
    }

    private boolean matches(String name) {

        return name.toLowerCase(java.util.Locale.ROOT).contains(query.strip().toLowerCase(java.util.Locale.ROOT));
    }

    private final class SelectBrush implements Runnable {

        private final Brush entry;

        SelectBrush(Brush entry) {

            this.entry = entry;
        }

        boolean selected() {

            return entry.id().equals(brushId);
        }

        @Override
        public void run() {

            view.remember();
            brushId = entry.id();
            brushEditor.resetBrushNavigation();
            view.rebuildEditor();
        }
    }

    private final class CopyAction implements Runnable {

        private final EditorVariant source;

        private CopyAction(EditorVariant source) {

            this.source = source;
        }

        @Override
        public void run() {

            pendingCopy = source;
            selection = new CopySelection(view, source.brushes().size(), !brushes().isEmpty());
            view.rebuildEditor();
        }
    }

    private void cancelCopy() {

        pendingCopy = null;
        query = "";
        recipeList();
    }

    private void confirmCopy() {

        var result = new ArrayList<Brush>();
        if (selection.append()) {
            result.addAll(brushes());
        }

        for (var entry : selection.collect(pendingCopy.brushes())) {
            result.add(entry.duplicate().rename(entry.name()));
        }

        if (readOnly()) {
            recipe(recipe().save(new DecorationVariant(variant().id(), result)));
        }
        else {
            recipe(withBrushes(result));
        }

        brushId = null;
        cancelCopy();
    }

    private void buildCopy() {

        view.heading("Copy brushes");
        String destination = editingBase() ? "Biome base" : variant().name();
        view.note("To " + biome() + " / " + destination + ". Shared generation settings stay unchanged.");
        view.row("Cancel copy", this::cancelCopy);
        if (pendingCopy != null) {
            view.note("From " + pendingCopy.name());
            if (readOnly()) {
                view.note("This creates an independent recipe. Future base changes will no longer apply.");
                if (recipe().savedVariant(variant().id()) != null) {
                    view.note("The saved recipe for this variant will be overwritten.");
                }
            }

            var names = new ArrayList<String>();
            for (var entry : pendingCopy.brushes()) {
                names.add(entry.name());
            }

            if (selection.preview(names, brushes().size(), 64)) {
                view.row(selection.append() ? "Confirm append brushes" : "Confirm replace brushes", this::confirmCopy);
            }

            return;
        }

        view.filter(query, "Filter source biomes and variants", this::filter);
        var biomes = new TreeSet<String>();
        for (String id : BiomeRelationships.defaults().group("catalogue")) {
            biomes.add(BiomeIds.canonical(id));
        }

        biomes.addAll(session.draft().decorations().biomes().keySet());
        biomes.addAll(session.draft().regions().biomes().keySet());
        for (String biome : biomes) {
            String name = WorkbenchScreen.name(biome.replace("minecraft:", ""));
            var sources = new ArrayList<EditorVariant>();
            sources.add(new EditorVariant("Biome base", session.draft().decorations().recipe(biome).brushes()));
            sources.addAll(variants(biome));
            for (var entry : sources) {
                String title = name + " / " + entry.name();
                if (!entry.brushes().isEmpty() && matches(title + " " + biome)) {
                    view.row(title, new CopyAction(new EditorVariant(title, entry.brushes())));
                }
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

        if (editingBrush) {
            int i = 0;
            for (var entry : brushes()) {
                var link = new SelectBrush(entry);
                view.brushLink(++i + ". " + entry.name(), link::selected, link);
            }
        }

        view.recipeAction("Variants", true, this::openVariants);
        if (readOnly()) {
            if (!subpage) {
                view.recipeAction("Inspect brush", brush() != null, this::inspect);
            }

            if (!copyRecipe) {
                view.recipeAction("Copy brushes", true, this::startCopy);
            }

            return;
        }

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
            view.recipeAction("Copy brushes", true, this::startCopy);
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

    private void startCopy() {

        view.remember();
        query = "";
        copyRecipe = true;
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    public void build() {

        if (!brushPicker && !copyRecipe && !editingBrush) {
            view.surfaceTargets(session.draft().regions().variants(biome()), variant().id(), !editingBase(),
                this::selectTarget);
        }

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
            if (editingBase()) {
                view.heading("Biome base");
                view.note("Changes affect every variant inheriting these brushes.");
            }
            else if (inherited()) {
                view.heading("Inherited brushes");
                var saved = recipe().savedVariant(variant().id());
                if (saved == null) {
                    view.note("Inspect any brush below. Override the whole recipe to edit a separate copy.");
                    view.row("Override entire recipe", this::toggleInheritance);
                }
                else {
                    view.note("This variant follows the biome base. Its previous brushes are saved.");
                    view.row("Restore saved recipe", this::toggleInheritance);
                }
            }
            else {
                view.heading("Independent brushes");
                view.note("Inherit to follow the biome base again. Your current brushes will be saved.");
                view.row("Inherit brushes", this::toggleInheritance);
            }

            view.heading("Generation order (all variants)");
            String order = recipe().vanillaFirst() ? "After" : "Before";
            if (editingBase()) {
                view.row("RTG brushes: " + order + " vanilla vegetation", this::toggleVanillaFirst);
            }
            else {
                view.note(order + " vanilla vegetation. Change this on the Biome base tab.");
            }
            view.note("Earlier brushes place first. Surface painting always runs before vegetation.");
            view.heading("Decoration brushes");

            view.filter(query, "Filter brushes by name or type", this::filter);
            int i = 0;
            int shown = 0;
            for (var entry : brushes()) {
                i++;
                if (!matches(entry.name() + " " + entry.type())) {
                    continue;
                }

                shown++;
                var choice = new SelectBrush(entry);
                String status = entry.enabled() ? "" : " (off)";
                view.selectableRow(i + ". " + entry.name() + status, entry.name(), choice::selected, choice);
            }

            if (shown == 0 && !brushes().isEmpty()) {
                view.note("No matching brushes.");
            }

            if (b != null) {
                view.heading(b.name());
                view.note(b.enabled() ? "Enabled" : "Disabled");
                view.note("Placement / " + b.target().label);
                if (b.type().equals("rtg:icebergs")) {
                    view.note(Math.round(b.settings(IcebergSettings.class).siteChance() * 100) + "% site occupancy");
                }
                else {
                    view.note(b.attempts() + " attempts per chunk");
                    view.note("Patch scale " + b.patchScale() + " blocks / Strength " + b.patchStrength());
                }
            }

            if (brushes().isEmpty()) {
                view.note(
                    "No RTG brushes in this recipe yet. Inherited features keep their existing behaviour until you change them.");
            }

            return;
        }

        if (readOnly()) {
            view.heading("Inherited brush / Read only");
            view.note("Return to the recipe and override it to edit this variant.");
            view.inspect(true);
            try {
                brushEditor.build(b);
            }
            finally {
                view.inspect(false);
            }
        }
        else {
            brushEditor.build(b);
        }
    }

    private void inspect() {

        view.remember();
        editingBrush = true;
        view.resetRecipeScroll();
        view.rebuildEditor();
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
