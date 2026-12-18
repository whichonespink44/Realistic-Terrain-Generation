package com.whichonespink.rtg.workbench.editor.decoration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import com.whichonespink.rtg.Rtg;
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
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;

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
    private String variantId;
    private boolean editingBase;
    private boolean managingVariants, deletingVariant;
    private EditorVariant pendingCopy;
    private String newName;
    private String newId;
    private boolean duplicating;
    private boolean editingBrush, brushPicker, copyRecipe;

    public RecipeEditor(WorkbenchEditingSession session, RecipeEditorView view) {

        this.session = session;
        this.view = view;
        brushEditor = new BrushEditor(session, view, this);
    }

    public void resetNavigation() {

        brushId = null;
        variantId = null;
        editingBase = false;
        newName = null;
        newId = null;
        managingVariants = false;
        deletingVariant = false;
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

        return variantId + "/" + editingBase + "/" + managingVariants + "/" + brushId + "/" + copyRecipe + "/" + brushEditor.addingVariant() + "/" + editingBrush + "/" + brushPicker;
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

    private record EditorVariant(String id, String name, double weight, List<Brush> brushes) {

    }

    private List<EditorVariant> variants() {

        return variants(BiomeIds.canonical(view.selectedBiome()));
    }

    private List<EditorVariant> variants(String biome) {

        var entries = new ArrayList<EditorVariant>();
        var draft = session.draft();
        var content = draft.decorations().recipe(biome);
        for (var definition : draft.regions().variants(biome)) {
            entries.add(new EditorVariant(definition.id(), definition.name(), definition.weight(),
                content.brushesFor(definition.id())));
        }

        return entries;
    }

    private void saveVariants(List<EditorVariant> entries, BiomeRecipe content, SurfaceBook ground) {

        var definitions = new ArrayList<RegionVariant>();
        for (var entry : entries) {
            definitions.add(new RegionVariant(entry.id(), entry.name(), entry.weight()));
        }

        var draft = session.draft();
        String biome = BiomeIds.canonical(view.selectedBiome());
        var regions = draft.regions().with(biome, definitions);
        session.edit(draft.withRegions(regions).withDecorations(draft.decorations().with(biome, content))
            .withSurface(draft.surface().ground(ground)));
    }

    private EditorVariant variant() {

        if (variantId == null) {
            variantId = WorkbenchPreferences.read().recipeVariants().get(BiomeIds.canonical(view.selectedBiome()));
        }

        for (var variant : variants()) {
            if (variant.id().equals(variantId)) {
                return variant;
            }
        }

        var first = variants().getFirst();
        variantId = first.id();
        return first;
    }

    private boolean inherited() {

        var saved = recipe().savedVariant(variant().id());
        return saved == null || saved.inherit();
    }

    private List<Brush> brushes() {

        return editingBase ? recipe().brushes() : variant().brushes();
    }

    private BiomeRecipe withBrushes(List<Brush> brushes) {

        if (editingBase || inherited()) {
            return recipe().brushes(brushes);
        }

        return recipe().save(new DecorationVariant(variant().id(), brushes));
    }

    private void toggleInheritance() {

        recipe(recipe().inherit(variant().id(), !inherited()));
        editingBase = false;
        brushId = null;
        view.rebuildEditor();
    }

    private void editBase() {

        editingBase = true;
        brushId = null;
        closeVariants();
    }

    private void editSelected() {

        editingBase = false;
        brushId = null;
        closeVariants();
    }

    private void replaceVariant(EditorVariant replacement) {

        var variants = new ArrayList<>(variants());
        for (int i = 0; i < variants.size(); i++) {
            if (variants.get(i).id().equals(replacement.id())) {
                variants.set(i, replacement);
            }
        }

        saveVariants(variants, recipe(), session.draft().surface().ground());
    }

    private void openVariants() {

        view.remember();
        managingVariants = true;
        deletingVariant = false;
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    private void closeVariants() {

        if (newName != null) {
            session.error("");
        }

        newName = null;
        newId = null;
        managingVariants = false;
        deletingVariant = false;
        recipeList();
    }

    private void chooseVariant(String id) {

        view.remember();
        variantId = id;
        editingBase = false;
        try {
            WorkbenchPreferences.saveRecipeVariant(BiomeIds.canonical(view.selectedBiome()), id);
        }
        catch (IOException exception) {
            Rtg.LOGGER.warn("Could not save Workbench variant selection", exception);
        }

        brushId = null;
        editingBrush = false;
        brushPicker = false;
        deletingVariant = false;
        brushEditor.resetBrushNavigation();
        view.rebuildEditor();
    }

    private void addVariant() {

        beginVariant("", false);
    }

    private void duplicateVariant() {

        String name = variant().name();
        beginVariant(name.substring(0, Math.min(name.length(), 75)) + " copy", true);
    }

    private void beginVariant(String name, boolean duplicate) {

        duplicating = duplicate;
        newName = name;
        newId = null;
        deletingVariant = false;
        view.resetRecipeScroll();
        view.rebuildEditor();
    }

    private void cancelCreation() {

        newName = null;
        newId = null;
        session.error("");
        view.rebuildEditor();
    }

    private void changeName(String name) {

        newName = name;
    }

    private void changeId(String id) {

        newId = id;
    }

    private boolean unavailable(String id) {

        if (id.equals("rtg:default") || recipe().savedVariant(id) != null) {
            return true;
        }

        for (var definition : session.draft().regions().variants(BiomeIds.canonical(view.selectedBiome()))) {
            if (definition.id().equals(id)) {
                return true;
            }
        }

        return false;
    }

    private void suggestId() {

        newName = newName.strip();
        if (newName.isBlank()) {
            session.error("Enter a variant name.");
            return;
        }

        String path = newName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        String base = "rtg:" + (path.isEmpty() ? "variant" : path);
        newId = base;
        int suffix = 2;
        while (unavailable(newId)) {
            newId = base + "_" + suffix++;
        }

        session.error("");
        view.rebuildEditor();
    }

    private void reviseName() {

        newId = null;
        session.error("");
        view.rebuildEditor();
    }

    private void createVariant() {

        String id = newId.strip();
        if (!RegionVariant.validId(id)) {
            session.error("Enter a namespaced ID such as rtg:young_woodland.");
            return;
        }

        if (unavailable(id)) {
            session.error("This ID is reserved or already used in this biome.");
            return;
        }

        var variants = new ArrayList<>(variants());
        if (variants.size() >= 64) {
            session.error("This biome already has 64 variants.");
            return;
        }

        var content = recipe();
        var ground = session.draft().surface().ground();
        if (duplicating) {
            String biome = BiomeIds.canonical(view.selectedBiome());
            ground = ground.variant(biome, id, ground.variants(biome).get(variant().id()));
            var saved = content.savedVariant(variant().id());
            if (saved != null) {
                content = content.save(new DecorationVariant(id, saved.inherit(), saved.brushes()));
            }
        }

        variants.add(new EditorVariant(id, newName, 0, content.brushesFor(id)));
        saveVariants(variants, content, ground);
        newName = null;
        newId = null;
        session.error("");
        chooseVariant(id);
    }

    private void buildCreation() {

        view.heading(duplicating ? "Duplicate variant" : "Add variant");
        if (newId == null) {
            view.textInput("Variant name", newName, 80, "Enter a display name", this::changeName);
            view.row("Review ID", this::suggestId);
        }
        else {
            view.note(newName);
            view.heading("Variant ID");
            view.textInput("Variant ID", newId, 256, "namespace:path", this::changeId);
            view.note("Changing the display name later keeps this ID. New variants start at zero weight.");
            view.row("Create variant", this::createVariant);
            view.row("Change name", this::reviseName);
        }

        view.row("Cancel", this::cancelCreation);
    }

    private void renameVariant(String name) {

        if (!name.isBlank() && name.length() <= 80) {
            var selected = variant();
            replaceVariant(new EditorVariant(selected.id(), name, selected.weight(), selected.brushes()));
        }
    }

    private void weight(double weight) {

        var selected = variant();
        try {
            replaceVariant(new EditorVariant(selected.id(), selected.name(), weight, selected.brushes()));
            session.error("");
        }
        catch (IllegalArgumentException exception) {
            session.error(exception.getMessage());
        }
    }

    private static String weightLabel(double value) {

        return Double.toString(value);
    }

    private void resetWeight() {

        weight(1);
        view.rebuildEditor();
    }

    private void requestDeleteVariant() {

        deletingVariant = true;
        view.rebuildEditor();
    }

    private void deleteVariant() {

        var variants = new ArrayList<>(variants());
        var removed = variant();
        variants.remove(removed);
        var retained = new ArrayList<>(recipe().variants());
        retained.remove(recipe().savedVariant(removed.id()));
        try {
            String biome = BiomeIds.canonical(view.selectedBiome());
            var ground = session.draft().surface().ground().variant(biome, removed.id(), null);
            saveVariants(variants, recipe().variants(retained), ground);
            session.error("");
            chooseVariant(variants.getFirst().id());
        }
        catch (IllegalArgumentException exception) {
            session.error(exception.getMessage());
            view.rebuildEditor();
        }
    }

    private void buildVariants() {

        if (newName != null) {
            buildCreation();
            return;
        }

        view.heading("Decoration variants");
        view.note("Inherited variants share the biome base. Override to edit only this variant.");
        for (var entry : variants()) {
            view.row((entry.id().equals(variant().id()) ? "> " : "") + entry.name(), new VariantAction(entry, false));
        }

        var selected = variant();
        view.note("ID: " + selected.id());
        view.textInput("Variant name", selected.name(), 80, "Renaming does not change regional assignments.",
            this::renameVariant);
        view.number("Assignment weight", selected.weight(), 0, 100,
            "Relative chance per region. Zero excludes this variant; at least one must remain positive.",
            this::weight, RecipeEditor::weightLabel, this::resetWeight);
        if (variants().size() < 64) {
            view.row("Add variant", this::addVariant);
            view.row("Duplicate variant", this::duplicateVariant);
        }

        if (variants().size() > 1) {
            if (deletingVariant) {
                view.note("Delete this variant and all its brushes?");
                view.row("Confirm delete variant", this::deleteVariant);
                view.row("Cancel deletion", this::openVariants);
            }
            else {
                view.row("Delete variant", this::requestDeleteVariant);
            }
        }

        view.row(inherited() ? "Override brushes" : "Inherit brushes", this::toggleInheritance);
        view.row("Edit biome base", this::editBase);
        if (!inherited()) {
            view.row("Edit selected brushes", this::editSelected);
        }
    }

    private final class VariantAction implements Runnable {

        private final EditorVariant value;
        private final boolean copy;

        private VariantAction(EditorVariant value, boolean copy) {

            this.value = value;
            this.copy = copy;
        }

        @Override
        public void run() {

            if (copy) {
                pendingCopy = value;
                if (brushes().isEmpty()) {
                    confirmCopy();
                }
                else {
                    view.rebuildEditor();
                }
            }
            else {
                chooseVariant(value.id());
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
        view.note("Only the selected variant's brushes are replaced. Shared biome policies are retained.");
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
                    new VariantAction(entry, true));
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

        if (managingVariants) {
            view.recipeAction("< Recipe", true, this::closeVariants);
            return;
        }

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
        if (managingVariants) {
            buildVariants();
            return;
        }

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
