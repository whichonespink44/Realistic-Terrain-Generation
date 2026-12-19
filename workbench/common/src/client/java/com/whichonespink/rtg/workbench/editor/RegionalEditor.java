package com.whichonespink.rtg.workbench.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.region.BiomeRegions;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.workbench.editor.decoration.RecipeEditorView;

/**
 * Edits shared identities and their owned settings in one draft change.
 */
public final class RegionalEditor {

    private final WorkbenchEditingSession session;
    private String query = "";
    private final RecipeEditorView view;
    private boolean deletingVariant;
    private boolean duplicating;
    private boolean renaming;
    private String newName;
    private String newId;

    public RegionalEditor(WorkbenchEditingSession session, RecipeEditorView view) {

        this.session = session;
        this.view = view;
    }

    public void resetNavigation() {

        if (newName != null || renaming) {
            session.error("");
        }

        query = "";
        newName = null;
        newId = null;
        renaming = false;
        deletingVariant = false;
    }

    public String route() {

        if (renaming) {
            return "rename";
        }

        if (deletingVariant) {
            return "delete";
        }

        if (newName != null) {
            return newId == null ? "name" : "id";
        }

        return "list";
    }

    private String biome() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    private List<RegionVariant> variants() {

        return session.draft().regions().variants(biome());
    }

    private RegionVariant variant() {

        return session.selectedVariant(biome());
    }

    private BiomeRecipe recipe() {

        return session.draft().decorations().recipe(biome());
    }

    private SurfaceBook ground() {

        return session.draft().surface().ground();
    }

    private void saveVariants(List<RegionVariant> entries, BiomeRecipe content, SurfaceBook ground) {

        var draft = session.draft();
        String biome = biome();
        var regions = draft.regions().with(biome, entries);
        var updated = draft.withRegions(regions);
        if (!content.equals(recipe())) {
            updated = updated.withDecorations(draft.decorations().with(biome, content));
        }

        if (!ground.equals(ground())) {
            updated = updated.withSurface(draft.surface().ground(ground));
        }

        session.edit(updated);
    }

    private void replaceVariant(RegionVariant replacement) {

        var entries = new ArrayList<>(variants());
        entries.set(entries.indexOf(variant()), replacement);
        saveVariants(entries, recipe(), ground());
    }

    private boolean inherited() {

        var saved = recipe().savedVariant(variant().id());
        return saved == null || saved.inherit();
    }

    private void toggleInheritance() {

        var draft = session.draft();
        var updated = recipe().inherit(variant().id(), !inherited());
        session.edit(draft.withDecorations(draft.decorations().with(biome(), updated)));
        view.rebuildEditor();
    }

    private void chooseVariant(String id) {

        view.remember();
        resetNavigation();
        session.chooseVariant(biome(), id);
        session.error("");
        view.rebuildEditor();
    }

    private void beginRename() {

        view.remember();
        newId = variant().id();
        renaming = true;
        session.error("");
        view.rebuildEditor();
    }

    private void confirmRename() {

        String id = newId.strip();
        if (!validNewId(id)) {
            return;
        }

        var selected = variant();
        var entries = new ArrayList<>(variants());
        entries.set(entries.indexOf(selected), new RegionVariant(id, selected.name(), selected.weight()));
        var saved = new ArrayList<>(recipe().variants());
        for (int i = 0; i < saved.size(); i++) {
            var entry = saved.get(i);
            if (entry.id().equals(selected.id())) {
                saved.set(i, new DecorationVariant(id, entry.inherit(), entry.brushes()));
                break;
            }
        }

        var surface = ground().variants(biome()).get(selected.id());
        var updated = ground().variant(biome(), selected.id(), null).variant(biome(), id, surface);
        saveVariants(entries, recipe().variants(saved), updated);
        chooseVariant(id);
    }

    private boolean validNewId(String id) {

        if (!RegionVariant.validId(id)) {
            session.error("Enter a namespaced ID such as rtg:young_woodland.");
            return false;
        }

        if (unavailable(id)) {
            session.error("This ID is reserved or already used in this biome.");
            return false;
        }

        return true;
    }

    private void renameForm() {

        view.heading("Rename ID");
        view.note("Current ID " + variant().id());
        view.textInput("Variant ID", newId, 256, "namespace:path", this::changeId);
        view.note("Changing this ID can move territories, surface patches and decorations across the biome.");
        view.note("Saved surface and recipe overrides follow the new ID. Update external packs separately.");
        view.row("Confirm rename ID", this::confirmRename);
        view.row("Cancel", this::cancelCreation);
    }

    private void cancelDelete() {

        deletingVariant = false;
        view.rebuildEditor();
    }

    private void openSurface() {

        session.surfaceVariant(biome(), true);
        view.select(WorkbenchSection.SURFACE);
    }

    private void openRecipe() {

        session.surfaceVariant(biome(), true);
        view.select(WorkbenchSection.DECORATIONS);
    }

    private record Select(RegionalEditor editor, String id) implements Runnable {

        @Override
        public void run() {

            editor.chooseVariant(id);
        }
    }

    private void addVariant() {

        beginVariant("", false);
    }

    private void duplicateVariant() {

        String name = variant().name();
        beginVariant(name.substring(0, Math.min(name.length(), 75)) + " copy", true);
    }

    private void beginVariant(String name, boolean duplicate) {

        view.remember();
        duplicating = duplicate;
        newName = name;
        newId = null;
        deletingVariant = false;
        view.rebuildEditor();
    }

    private void cancelCreation() {

        resetNavigation();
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

        if (id.equals("rtg:default") || recipe().savedVariant(id) != null || ground().variants(biome()).containsKey(
            id)) {
            return true;
        }

        for (var definition : variants()) {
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
        if (!validNewId(id)) {
            return;
        }

        var variants = new ArrayList<>(variants());
        if (variants.size() >= BiomeRegions.MAX_VARIANTS) {
            session.error("This biome already has 64 variants.");
            return;
        }

        var content = recipe();
        var ground = session.draft().surface().ground();
        if (duplicating) {
            String biome = biome();
            ground = ground.variant(biome, id, ground.variants(biome).get(variant().id()));
            var saved = content.savedVariant(variant().id());
            if (saved != null) {
                content = content.save(new DecorationVariant(id, saved.inherit(), saved.brushes()));
            }
        }

        variants.add(new RegionVariant(id, newName, 0));
        saveVariants(variants, content, ground);
        resetNavigation();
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
            replaceVariant(new RegionVariant(selected.id(), name, selected.weight()));
        }
    }

    private void weight(double weight) {

        var selected = variant();
        try {
            replaceVariant(new RegionVariant(selected.id(), selected.name(), weight));
            session.error("");
        }
        catch (IllegalArgumentException exception) {
            session.error(exception.getMessage());
            view.rebuildEditor();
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

        view.remember();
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

    private void filter(String value) {

        query = value;
    }

    public void build() {

        if (renaming) {
            renameForm();
            return;
        }

        if (deletingVariant) {
            view.heading("Delete " + variant().name() + "?");
            view.note("This removes the regional ID and all its saved surface and recipe overrides.");
            view.row("Confirm delete variant", this::deleteVariant);
            view.row("Cancel deletion", this::cancelDelete);
            return;
        }

        if (newName != null) {
            buildCreation();
            return;
        }

        view.heading("Regional variants");
        view.note("Choose the variant to use in Surface and Decorations.");
        if (variants().size() > 5) {
            view.filter(query, "Search variant names and IDs", this::filter);
        }

        for (var entry : variants()) {
            String text = entry.name() + " " + entry.id();
            if (variants().size() > 5 && !text.toLowerCase(Locale.ROOT).contains(
                query.strip().toLowerCase(Locale.ROOT))) {
                continue;
            }

            view.row((entry.id().equals(variant().id()) ? "> " : "") + entry.name(), new Select(this, entry.id()));
        }

        var selected = variant();
        view.heading("Identity and distribution");
        double total = 0;
        for (var entry : variants()) {
            total += entry.weight();
        }

        view.note(String.format(Locale.ROOT, "Relative share %.1f%% of regions in this biome",
            100 * selected.weight() / total));
        view.note("ID: " + selected.id());
        view.row("Rename ID", this::beginRename);
        view.textInput("Variant name", selected.name(), 80, "Renaming does not change regional assignments.",
            this::renameVariant);
        view.number("Assignment weight", selected.weight(), 0, 100,
            "Relative chance per region. Zero excludes this variant. At least one must remain positive.",
            this::weight, RegionalEditor::weightLabel, this::resetWeight);
        if (variants().size() < BiomeRegions.MAX_VARIANTS) {
            view.row("Add variant", this::addVariant);
            view.row("Duplicate variant", this::duplicateVariant);
        }

        if (variants().size() > 1) {
            view.row("Delete variant", this::requestDeleteVariant);
        }

        view.heading("Decorations");
        view.note(inherited() ? "Inheriting biome brushes" : "Using independent brushes");
        view.row(inherited() ? "Override entire recipe" : "Inherit brushes", this::toggleInheritance);
        view.row("Open recipe", this::openRecipe);
        view.heading("Surface");
        surfaceSummary(session, view, biome());
        view.row("Open surface", this::openSurface);
        new RegionalPatchScale(session, view, biome()).build();
    }

    public static void surfaceSummary(WorkbenchEditingSession session, WorkbenchEditorView view, String biome) {

        var selected = session.selectedVariant(biome);
        var saved = session.draft().surface().ground().variants(biome).get(selected.id());
        if (saved == null) {
            view.note(selected.name() + " inherits the biome surface.");
            return;
        }

        if (saved.paused()) {
            view.note(
                selected.name() + " inherits the biome surface. " + saved.settings().size() + " saved overrides.");
            return;
        }

        int active = 0;
        for (var choice : saved.settings().values()) {
            if (choice.active()) {
                active++;
            }
        }

        view.note(selected.name() + " / " + active + " active overrides, " + (saved.settings().size() - active)
            + " saved but inactive.");
    }
}
