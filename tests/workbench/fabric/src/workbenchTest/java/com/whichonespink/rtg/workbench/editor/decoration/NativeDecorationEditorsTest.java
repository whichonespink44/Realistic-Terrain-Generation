package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.nativefeature.VanillaDecorationBaseline;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Exercises deposit limits and inherited-decoration controls through recording views.
 *
 * <p>Supplied feature lists check filtering, saved overrides, height validation and navigation
 * resets. Assertions protect the selected recipe and unrelated draft values. These tests evaluate
 * editor callbacks and policies without placing ore or running native features.</p>
 */
public final class NativeDecorationEditorsTest {

    public static void run() {

        deposits();
        inherited();
        forest();
        surfaceFormations();
    }

    private static void deposits() {

        Fixture f = new Fixture("ocean");
        f.view.features = List.of(new NativeDecorationEditorView.Feature("example:zinc", 6, true),
            new NativeDecorationEditorView.Feature("example:zinc", 7, true),
            new NativeDecorationEditorView.Feature("example:plant", 9, false),
            new NativeDecorationEditorView.Feature(null, 6, true));
        f.depositList();
        var titles = new ArrayList<>(f.view.rows.keySet());
        var sorted = new ArrayList<>(titles);
        sorted.sort(String::compareTo);
        check(titles.equals(sorted) && titles.size() == 10, "Sorted union of live, default and saved deposits");
        check(titles.stream().noneMatch(v -> v.contains("plant")), "Only ore features are listed");
        f.press("minecraft:ore_dirt [OFF]");
        f.depositList();
        check(f.view.inputs.size() == 2, "Selecting a deposit opens height controls");
        f.press("Clear local restriction (global cap remains)");
        check(f.recipe().depositLimits().get("minecraft:ore_dirt").equals(OreDeposits.UNRESTRICTED),
            "Clear stores an explicit override instead of inheriting the disabled ocean default");
        check(!OreDeposits.globallyAllowed("minecraft:ore_dirt", 61), "Local override doesn't alter the global cap");
        f.press("Restore inherited limit");
        check(!f.recipe().depositLimits().containsKey("minecraft:ore_dirt")
                && !OreDeposits.limit(f.session.draft().decorations(), "minecraft:ocean", "minecraft:ore_dirt").enabled(),
            "Restore removes the override and exposes the ocean default");
        f.depositList();
        f.press("Disabled");
        check(f.limit().enabled(), "Toggle uses the current inherited limit");
        f.depositList();
        f.view.inputs.get(true).accept(" -20 ");
        f.view.inputs.get(false).accept("100");
        check(f.limit().equals(new OreDeposits.Limit(true, -20, 100)), "Successive height edits retain the latest other bound");
        for (String invalid : List.of("bad", "-65", "101")) {
            var before = f.session.draft();
            try {
                f.view.inputs.get(true).accept(invalid);
                throw new AssertionError("Invalid minimum accepted: " + invalid);
            }
            catch (IllegalArgumentException expected) {
                check(f.session.draft().equals(before), "Invalid input leaves the draft unchanged");
            }
        }

        try {
            f.view.inputs.get(false).accept("320");
            throw new AssertionError("Invalid maximum accepted");
        }
        catch (IllegalArgumentException expected) {
            check(f.limit().maxY() == 100, "Invalid maximum leaves the range unchanged");
        }

        f.view.inputs.get(true).accept("-64");
        f.view.inputs.get(false).accept("319");
        check(f.limit().equals(OreDeposits.UNRESTRICTED), "Inclusive world bounds are accepted");
        f.press("< All deposits");
        f.depositList();
        check(f.view.inputs.isEmpty(), "Back returns to the deposit list");
        f.press("example:zinc [-64 to 319]");
        f.deposit.resetNavigation();
        f.view.biome = "forest";
        f.depositList();
        check(f.view.inputs.isEmpty(), "Navigation reset clears selected deposit before changing biome");
        f.view.biome = "ocean";
        check(f.recipe().brushes().equals(f.originalRecipe.brushes()) && f.recipe().overrides().equals(f.originalRecipe.overrides())
            && f.recipe().vanillaFirst() == f.originalRecipe.vanillaFirst(), "Deposit edits preserve other recipe controls");
        f.unchangedOtherSettings();
    }

    private static void inherited() {

        Fixture f = new Fixture("forest");
        String baseline = VanillaDecorationBaseline.features("minecraft:forest").stream().sorted().findFirst().orElseThrow();
        f.view.features = List.of(new NativeDecorationEditorView.Feature("example:plant", 9, false),
            new NativeDecorationEditorView.Feature("example:local", 2, false),
            new NativeDecorationEditorView.Feature(baseline, 2, false),
            new NativeDecorationEditorView.Feature("example:ore", 6, true),
            new NativeDecorationEditorView.Feature(null, 9, false));
        f.inheritedList();
        check(f.view.rows.containsKey("[ON] " + baseline) && f.view.rows.containsKey("[ON] example:plant")
            && f.view.rows.containsKey("[OFF] example:missing"), "Live eligible features and missing saved overrides remain visible");
        check(!f.view.rows.containsKey("[ON] example:local") && !f.view.rows.containsKey("[ON] example:ore"),
            "Unaudited local modifications and ore stages remain excluded");
        List<String> ids = f.view.rows.keySet().stream().filter(v -> v.startsWith("[")).map(v -> v.substring(v.indexOf(']') + 2)).toList();
        var sorted = new ArrayList<>(ids);
        sorted.sort(String::compareTo);
        check(ids.equals(sorted), "Inherited features are sorted by ID");
        f.press("Disable vanilla surface decorations");
        check(f.recipe().suppressVanilla() && !f.recipe().suppressAll() && f.recipe().overrides().isEmpty(),
            "Vanilla bulk action clears individual overrides");
        check(!f.recipe().allows("minecraft:forest", baseline, 2) && f.recipe().allows("minecraft:forest", "example:plant", 9),
            "Vanilla suppression preserves mod additions");
        f.inheritedList();
        f.press("[OFF] " + baseline);
        check(f.recipe().allows("minecraft:forest", baseline, 2), "Individual override can enable a suppressed feature");
        f.press("TEST: Disable all listed decorations (including mods)");
        check(f.recipe().suppressAll() && !f.recipe().suppressVanilla() && f.recipe().overrides().isEmpty(),
            "Disable all clears overrides and selects the correct mode");
        check(!f.recipe().allows("minecraft:forest", "example:plant", 9), "Disable all includes mod vegetation");
        f.inheritedList();
        f.press("[OFF] example:plant");
        f.press("Restore inherited decorations");
        check(!f.recipe().suppressAll() && !f.recipe().suppressVanilla() && f.recipe().overrides().isEmpty(),
            "Restore clears both suppression flags and overrides");
        check(f.recipe().brushes().equals(f.originalRecipe.brushes()) && f.recipe().depositLimits().equals(f.originalRecipe.depositLimits())
            && f.recipe().vanillaFirst() == f.originalRecipe.vanillaFirst(), "Bulk actions retain brush IDs, order and deposit limits");
        f.unchangedOtherSettings();
    }

    private static void forest() {

        for (String biome : List.of("forest", "minecraft:forest")) {
            Fixture f = new Fixture(biome);
            f.inheritedList();
            check(f.view.rows.size() == 4 && f.view.rows.containsKey("[OFF] example:missing"),
                "Missing Forest baseline entries aren't invented, but saved overrides remain");
            f.press("Restore inherited decorations");
            f.inheritedList();
            check(f.view.rows.size() == 3 && f.view.notes.contains("No supported surface features registered for this biome."),
                "Forest without live features or overrides shows an empty list for either ID spelling");
            String baseline = VanillaDecorationBaseline.features("minecraft:forest").stream().sorted().findFirst().orElseThrow();
            f.view.features = List.of(new NativeDecorationEditorView.Feature(baseline, 9, false));
            f.inheritedList();
            check(f.view.rows.containsKey("[ON] " + baseline), "Live Forest baseline entries remain visible");
        }
    }

    private static void surfaceFormations() {

        for (String biome : List.of("ice_spikes", "desert", "frozen_ocean", "deep_frozen_ocean")) {
            Fixture f = new Fixture(biome);
            String key = BiomeIds.canonical(biome);
            f.inheritedList();
            f.press("Disable vanilla surface decorations");
            for (String feature : BiomeRecipe.surfaceStructures(key)) {
                f.inheritedList();
                check(f.view.rows.containsKey("[ON] " + feature), "Surface formation starts enabled");
                f.press("[ON] " + feature);
                check(!f.recipe().allows(key, feature, 4), "Surface formation can be disabled");
                f.press("Restore inherited decorations");
                f.inheritedList();
                check(f.view.rows.containsKey("[OFF] " + feature), "Bulk action retains the formation selection");
                f.press("[OFF] " + feature);
                check(f.recipe().allows(key, feature, 4), "Surface formation can be enabled again");
            }

            f.unchangedOtherSettings();
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class Fixture {

        final WorkbenchEditingSession session = new WorkbenchEditingSession();
        final View view = new View();
        final DepositEditor deposit = new DepositEditor(session, view);
        final InheritedDecorationEditor inherited = new InheritedDecorationEditor(session, view);
        final BiomeRecipe originalRecipe = new BiomeRecipe(false, false, Map.of("example:missing", false),
            List.of(FallenTrees.create()), Map.of("example:saved", new OreDeposits.Limit(false, 0, 40)), true);
        final GenerationSettings original;

        Fixture(String biome) {

            view.biome = biome;
            original = GenerationSettings.completePreset().withDecorations(RecipeBook.empty().with(BiomeIds.canonical(biome), originalRecipe));
            session.load(new WorkbenchEditingSession.Source() {
                public long seed() {

                    return 42;
                }

                public GenerationSettings draft(long seed) {

                    return original;
                }

                public GenerationSettings applied() {

                    return original;
                }
            });
        }

        BiomeRecipe recipe() {

            return session.draft().decorations().recipe(BiomeIds.canonical(view.biome));
        }

        OreDeposits.Limit limit() {

            return OreDeposits.limit(session.draft().decorations(), BiomeIds.canonical(view.biome), "minecraft:ore_dirt");
        }

        void depositList() {

            view.clear();
            deposit.build();
        }

        void inheritedList() {

            view.clear();
            inherited.build();
        }

        void press(String label) {

            check(view.rows.containsKey(label), "Missing action: " + label);
            view.rows.get(label).run();
        }

        void unchangedOtherSettings() {

            check(session.draft().withDecorations(original.decorations()).equals(original) && session.applied().equals(original),
                "Edits preserve other authoring groups and the applied snapshot");
        }
    }

    private static final class View implements NativeDecorationEditorView {

        String biome;
        List<Feature> features = List.of();
        final Map<String, Runnable> rows = new LinkedHashMap<>();
        final Map<Boolean, Consumer<String>> inputs = new LinkedHashMap<>();
        final List<String> notes = new ArrayList<>();

        void clear() {

            rows.clear();
            inputs.clear();
            notes.clear();
        }

        public String selectedBiome() {

            return biome;
        }

        public List<Feature> nativeFeatures() {

            return features;
        }

        public void depositHeight(boolean minimum, int value, Consumer<String> change) {

            inputs.put(minimum, change);
        }

        public void row(String title, Runnable action) {

            rows.put(title, action);
        }

        public void note(String text) {

            notes.add(text);
        }

        public void heading(String text) {

        }

        public void number(String label, double value, double min, double max, String help, DoubleConsumer change, DoubleFunction<String> format, Runnable reset) {

        }

        public void remember() {

        }

        public void rebuildEditor() {

        }

        public void select(WorkbenchSection section) {

        }

        public void openTerrainPreview() {

        }

        public void openPregeneration() {

        }

        public void worldBiomeSelected(String id) {

        }
    }
}
