package com.whichonespink.rtg.workbench.editor.decoration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.google.gson.JsonObject;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.BrushOptions;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulderSettings;
import com.whichonespink.rtg.decoration.feature.boulder.SlabBoulders;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTreeSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.iceberg.IcebergSettings;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.feature.shrub.ShrubSettings;
import com.whichonespink.rtg.decoration.feature.shrub.Shrubs;
import com.whichonespink.rtg.decoration.feature.tree.TreeNames;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreePalette;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.workbench.editor.RegionalEditor;
import com.whichonespink.rtg.workbench.editor.RegionalPatchScale;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;
import com.whichonespink.rtg.workbench.nursery.TreeDetailModel;
import com.whichonespink.rtg.workbench.settings.WorkbenchPreferences;

/**
 * Exercises recipe actions and each brush family's controls through recording views.
 *
 * <p>Fixtures cover ordering, copying, defaults, bounds, weighted materials and picker navigation.
 * Callbacks are invoked in sequence to check that later edits retain the current draft rather
 * than restoring stale values. Tagged material fixtures also check picker eligibility.</p>
 *
 * <p>The suite checks authored settings and editor state. It doesn't generate decorations or
 * verify the visual layout of the Workbench screen.</p>
 */
public final class RecipeEditorTest {

    public static void run() throws Exception {

        var loader = FabricLoader.getInstance();
        var field = loader.getClass().getDeclaredField("configDir");
        field.setAccessible(true);
        Object previous = field.get(loader);
        Path config = Path.of("build", "recipe-editor-test", "config").toAbsolutePath();
        Files.createDirectories(config);
        Files.deleteIfExists(config.resolve("rtg/workbench/view.json"));
        field.set(loader, config);
        try {
            runChecks();
        }
        finally {
            field.set(loader, previous);
        }
    }

    private static void runChecks() {

        ownership();
        actions();
        commonBrushControls();
        copying();
        regionalVariants();
        regionalIdentity();
        brushEdits();
        variants();
        detailDraft();
        placementFilters();
        groundPicker();
        treeControls();
        treeMaterials();
        patchControls();
        snowCoverageControls();
        patchMaterials();
        patchSpecialists();
        underwaterControls();
        underwaterMaterials();
        icebergControls();
        icebergMaterials();
        slabControls();
        slabMaterials();
        fallenTreeControls();
        fallenTreeMaterials();
        shrubControls();
        shrubMaterials();
        pickerRoutes();
        limitsAndUnknown();
    }

    private static void ownership() {

        Fixture f = new Fixture(List.of(FallenTrees.create()));
        f.build();
        String id = f.session.selectedVariant("minecraft:forest").id();
        f.view.targetChoice.accept(id);
        f.build();
        check(!f.view.actions.containsKey("Add brush"), "Inherited recipe is read only");
        f.view.filterChange.accept("missing brush");
        f.build();
        check(f.view.entries.isEmpty(), "Filter hides unrelated brushes");
        f.view.filterChange.accept("");
        f.build();
        f.view.entries.getFirst().run();
        f.build();
        f.action("Inspect brush");
        f.build();
        check(f.original.equals(f.session.draft()), "Inspection keeps the draft unchanged");
        f.action("< Recipe");
        f.build();
        f.row("Override entire recipe");
        f.build();
        f.view.entries.getFirst().run();
        f.build();
        f.action("Disable brush");
        check(f.recipe().brushes().getFirst().enabled() && !f.recipe().brushesFor(id).getFirst().enabled(),
            "Overriding brushes protects the base recipe");
    }

    private static void actions() {

        Fixture f = new Fixture(List.of());
        f.build();
        check(!f.view.actions.get("Configure").enabled && !f.view.actions.get("Duplicate").enabled,
            "Empty recipe disables selection actions");
        f.action("Add brush");
        f.build();
        f.row("Fallen Trees");
        Brush first = f.editor.brush();
        check(first != null && f.recipe().brushes().size() == 1 && f.editor.selectionRoute().endsWith("/true/false"),
            "Adding selects the new brush and opens its settings");
        f.build();
        f.action("< Recipe");
        f.build();
        check(!f.view.actions.get("Move up").enabled && !f.view.actions.get("Move down").enabled,
            "Single brush cannot move");
        f.action("Duplicate");
        Brush copy = f.editor.brush();
        check(!copy.id().equals(first.id()) && copy.name().endsWith(" copy")
                && copy.settings().equals(first.settings()) && copy.distribution().equals(first.distribution()),
            "Duplicate gets a new ID but retains settings and distribution");
        f.build();
        f.action("Move up");
        check(f.recipe().brushes().getFirst().id().equals(copy.id()) && f.editor.brush().id().equals(copy.id()),
            "Reordering preserves brush IDs and selection");
        f.build();
        f.action("Disable brush");
        check(!f.editor.brush().enabled() && f.recipe().brushes().get(1).enabled(),
            "Toggle is scoped to selected brush");
        f.build();
        f.action("Remove brush");
        check(f.editor.brush() == null && f.recipe().brushes().equals(List.of(first)), "Removal clears selection");
        f.build();
        f.row("RTG brushes: Before vanilla vegetation");
        check(f.recipe().vanillaFirst(), "Generation order toggles without replacing brushes");
        f.build();
        f.action("Disable all");
        check(f.recipe().brushes().stream().noneMatch(Brush::enabled), "Disable all retains the brush list");
        f.build();
        f.action("Enable all");
        check(f.recipe().brushes().equals(List.of(first)),
            "Enable all restores brushes without changing their settings");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Recipe actions preserve every other authoring group");
        check(f.session.applied().equals(GenerationSettings.completePreset()),
            "Recipe edits leave applied settings unchanged");
        f.action("Add brush");
        f.build();
        f.row("Trees");
        check(f.editor.brush().settings(TreeBrushSettings.class).variants().isEmpty(),
            "New tree brush starts without a default variant");
    }

    private static void copying() {

        Fixture f = new Fixture(List.of(FallenTrees.create()));
        BiomeRecipe source = new BiomeRecipe(true, false, Map.of("minecraft:trees_plains", false),
            List.of(TreePlacement.create()), Map.of("minecraft:ore_dirt", new OreDeposits.Limit(false, 1, 12)), true);
        f.session.edit(
            f.session.draft().withDecorations(f.session.draft().decorations().with("minecraft:plains", source)));
        f.build();
        f.action("Copy brushes");
        f.build();
        f.row("Plains / Plains");
        check(!f.recipe().brushes().equals(source.brushes()), "Copy waits for overwrite confirmation");
        f.build();
        f.row("Mode: Append");
        f.build();
        f.row("Confirm replace brushes");
        check(f.recipe().brushes().getFirst().settings().equals(source.brushes().getFirst().settings())
            && !f.recipe().brushes().getFirst().id().equals(source.brushes().getFirst().id())
            && f.editor.brush() == null, "Copy keeps settings with an independent identity");
        check(!f.recipe().suppressVanilla() && !f.recipe().vanillaFirst() && f.recipe().depositLimits().isEmpty(),
            "Copy retains destination shared policies");
        check(f.session.draft().decorations().recipe("minecraft:plains").equals(source),
            "Source recipe stays unchanged");
        f.build();
        f.view.entries.getFirst().run();
        f.build();
        f.action("Configure");
        f.build();
        f.view.inputs.get("Brush name").change.accept("Copied tree");
        check(f.session.draft().decorations().recipe("minecraft:plains").equals(source),
            "Editing the copy doesn't mutate its source");
    }

    private static void regionalIdentity() {

        Fixture f = new Fixture(List.of(FallenTrees.create()));
        String biome = "minecraft:forest";
        var draft = f.session.draft();
        var original = f.session.selectedVariant(biome);
        var saved = SurfaceOverride.empty().with("base.depth", 5)
            .with("base.top", "minecraft:podzol").active("base.top", false,
                Treatment.from(draft.surface().ground(), biome));
        var ground = draft.surface().ground().variant(biome, original.id(), saved);
        var recipe = f.recipe().inherit(original.id(), false).inherit(original.id(), true);
        f.session.edit(draft.withSurface(draft.surface().ground(ground))
            .withDecorations(draft.decorations().with(biome, recipe)));
        f.build();
        f.action("Variants");
        f.build();
        f.row("Duplicate variant");
        f.build();
        f.row("Review ID");
        f.build();
        f.row("Create variant");
        f.build();
        String prior = f.session.selectedVariant(biome).id();
        f.row("Rename ID");
        f.build();
        var before = f.session.draft();
        for (String invalid : List.of(original.id(), "rtg:default", "bad id", prior)) {
            f.view.inputs.get("Variant ID").change.accept(invalid);
            f.row("Confirm rename ID");
            check(f.session.draft() == before, "Rejected ID changed the draft");
        }

        String id = "example:woodland";
        f.view.inputs.get("Variant ID").change.accept(id);
        f.row("Confirm rename ID");
        f.build();
        var renamed = f.session.selectedVariant(biome);
        var overrides = f.session.draft().surface().ground().variants(biome);
        check(renamed.id().equals(id) && renamed.weight() == 0, "Renamed selection or weight lost");
        var reopened = new WorkbenchEditingSession();
        reopened.edit(f.session.draft());
        reopened.restoreSelections(WorkbenchPreferences.read().recipeVariants());
        check(reopened.selectedVariant(biome).equals(renamed), "Stored selection lost");
        check(saved.equals(overrides.get(id)) && saved.equals(overrides.get(original.id()))
            && !overrides.containsKey(prior), "Renamed active and dormant surface choices");
        check(f.recipe().savedVariant(prior) == null && f.recipe().savedVariant(id).inherit()
                && f.recipe().savedVariant(id).brushes().equals(recipe.savedVariant(original.id()).brushes()),
            "Dormant brush override lost");

        f.row("Override patch scale");
        f.build();
        f.view.numbers.get("Patch scale").change.accept(56);
        new RegionalPatchScale(f.session, f.view, null).build();
        f.view.numbers.get("Default patch scale").change.accept(24);
        var book = f.session.draft().surface().ground();
        check(book.patchScale(biome) == 56 && book.patchScale("minecraft:plains") == 24, "Patch scales coupled");
        f.row("Inherit patch scale");
        check(f.session.draft().surface().ground().patchScale(biome) == 24, "Scale did not return to inheritance");
        f.build();
        f.row("Delete variant");
        f.build();
        f.row("Confirm delete variant");
        check(f.session.draft().surface().ground().variants(biome).size() == 1
            && f.session.selectedVariant(biome).equals(original), "Delete left an orphan or changed the base");
    }

    private static void regionalVariants() {

        Fixture f = new Fixture(List.of(FallenTrees.create()));
        var original = f.recipe().brushes();
        f.build();
        f.action("Variants");
        f.build();
        f.view.numbers.get("Assignment weight").change.accept(0);
        check(f.session.draft().regions().variants(BiomeIds.canonical(f.view.selectedBiome())).getFirst().weight() == 1,
            "Cannot exclude every variant");
        f.row("Duplicate variant");
        f.build();
        f.row("Review ID");
        f.build();
        check(f.view.inputs.get("Variant ID").get().equals("rtg:forest_copy"), "ID suggested from copy name");
        f.row("Create variant");
        f.build();
        String biomeId = BiomeIds.canonical(f.view.selectedBiome());
        var variants = f.session.draft().regions().variants(biomeId);
        check(variants.size() == 2 && variants.get(1).weight() == 0, "Duplicate starts inactive");
        String id = variants.get(1).id();
        check(f.recipe().savedVariant(id) == null, "Duplicate inherits the base");
        f.row("Override entire recipe");
        f.build();
        f.view.inputs.get("Variant name").change.accept("Short forest");
        f.view.numbers.get("Assignment weight").change.accept(30);
        check(f.recipe().savedVariant(id) != null, "Rename and weight keep stable identity");
        var definition = f.session.draft().regions().variants(biomeId).get(1);
        check(definition.id().equals(id) && definition.name().equals("Short forest") && definition.weight() == 30,
            "Name and weight edits update the shared definition");
        f.view.select(WorkbenchSection.DECORATIONS);
        f.editor.resetNavigation();
        f.build();
        check(f.editor.selectionRoute().startsWith(id + "/"), "Navigation reset restores selected variant");
        RecipeEditor reopened = new RecipeEditor(f.session, f.view);
        reopened.build();
        check(reopened.selectionRoute().startsWith(id + "/"), "Reopened editor restores selected variant");
        f.action("Disable all");
        check(f.recipe().brushes().equals(original), "Variant edits preserve original brushes");
        check(!f.recipe().brushesFor(id).getFirst().enabled(), "Brush edit targets selected variant");
        f.build();
        f.action("Copy brushes");
        f.build();
        f.row("Forest / Forest");
        f.build();
        f.row("Cancel copy");
        check(!f.recipe().brushesFor(id).getFirst().enabled(), "Cancel preserves destination");
        f.build();
        f.action("Variants");
        f.build();
        f.row("Inherit brushes");
        f.build();
        check(f.recipe().brushesFor(id).equals(original), "Inherit restores base brushes");
        f.row("Override entire recipe");
        f.build();
        check(!f.recipe().brushesFor(id).getFirst().enabled(), "Override restores saved brushes");
        f.row("Delete variant");
        check(f.session.draft().regions().variants(biomeId).size() == 2, "Delete waits for confirmation");
        f.build();
        f.row("Confirm delete variant");
        check(f.session.draft().regions().variants(biomeId).size() == 1, "Delete removes the shared definition");
        check(f.recipe().variants().isEmpty() && f.recipe().brushes().equals(original),
            "Deletion keeps remaining variant intact");
        try {
            WorkbenchPreferences.saveRecipeVariant("minecraft:forest", id);
            f.session.restoreSelections(WorkbenchPreferences.read().recipeVariants());
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }

        f.view.select(WorkbenchSection.DECORATIONS);
        f.editor.resetNavigation();
        f.build();
        check(f.editor.selectionRoute().startsWith(variants.getFirst().id() + "/"),
            "Removed saved variant falls back to the remaining recipe");
        f.action("Variants");
        f.build();
        f.row("Add variant");
        f.build();
        f.view.inputs.get("Variant name").change.accept("Forest");
        f.row("Review ID");
        f.build();
        check(f.view.inputs.get("Variant ID").get().equals("rtg:forest_2"), "Existing ID receives suffix");
        for (String invalid : List.of("forest", "rtg:forest", "rtg:default", "rtg:Upper Case")) {
            f.view.inputs.get("Variant ID").change.accept(invalid);
            f.row("Create variant");
            check(!f.session.error().isEmpty() && f.session.draft().regions().variants(biomeId).size() == 1,
                "Invalid or duplicate ID leaves the draft intact");
        }

        f.row("Cancel");
        f.build();
        f.row("Add variant");
        f.build();
        f.view.inputs.get("Variant name").change.accept("  Silver  &   Gold! ");
        f.row("Review ID");
        f.build();
        check(f.view.inputs.get("Variant ID").get().equals("rtg:silver_gold"), "Normalised suggestion");
        f.view.inputs.get("Variant ID").change.accept("example:silver_grove");
        f.row("Create variant");
        var added = f.session.draft().regions().variants(biomeId).get(1);
        check(added.id().equals("example:silver_grove"), "Explicit namespaced ID");
        check(added.weight() == 0 && f.recipe().savedVariant(added.id()) == null
            && f.recipe().brushesFor(added.id()).equals(original), "New variant inherits the base at zero weight");
        check(f.session.applied().equals(GenerationSettings.completePreset()),
            "Variant editing leaves applied snapshot alone");
    }

    private static void brushEdits() {

        Brush initial = FallenTrees.create().rename("Kept name").enabled(false)
            .target(BrushTarget.values()[1]).filters(new PlacementFilter(2, 150, 3, List.of("#minecraft:dirt")))
            .distribution(new BrushDistribution(9, 140, .8));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        f.view.inputs.get("Brush name").change.accept("   ");
        check(f.editor.brush().name().equals("Kept name"), "Blank brush names are ignored");
        f.view.inputs.get("Brush name").change.accept("Renamed");
        f.view.numbers.get("Attempts / chunk").change.accept(7);
        f.view.numbers.get("Patch scale").change.accept(123);
        check(f.editor.brush().attempts() == 7 && f.editor.brush().patchScale() == 123
            && f.editor.brush().name().equals("Renamed"), "Consecutive callbacks read the latest brush");
        check(f.editor.brush().target() == initial.target()
                && f.editor.brush().distribution().filters().equals(initial.distribution().filters()),
            "Distribution edits preserve target and filters");
        f.action("Restore settings");
        Brush reset = f.editor.brush();
        check(reset.id().equals(initial.id()) && reset.name().equals("Renamed") && !reset.enabled()
                && reset.target() == initial.target() && reset.distribution().filters().equals(
                initial.distribution().filters())
                && reset.settings().equals(
                FallenTrees.create().settings()) && reset.attempts() == FallenTrees.create().attempts(),
            "Restore settings keeps identity, enabled state, target and filters");
        f.build();
        f.row("Placement filters");
        f.build();
        f.view.numbers.get("Minimum Y").change.accept(160);
        f.view.numbers.get("Maximum Y").change.accept(170);
        check(f.editor.brush().distribution().filters().minY() == 160
            && f.editor.brush().distribution().filters().maxY() == 170, "Filter edits preserve coupled bounds");
        f.row("Advanced IDs / tags");
        f.build();
        f.view.inputs.get("Allowed ground").text = "minecraft:stone, #minecraft:dirt";
        f.row("Set ground filter");
        check(f.editor.brush().distribution().filters().ground().equals(List.of("minecraft:stone", "#minecraft:dirt")),
            "Advanced filter input reads the current text");
        f.view.inputs.get("Allowed ground").text = "INVALID ID";
        Brush before = f.editor.brush();
        f.row("Set ground filter");
        check(f.editor.brush().equals(before) && f.session.error().startsWith("Invalid ground filter:")
                && f.view.inputs.get("Allowed ground").text.equals("INVALID ID"),
            "Malformed ground reports an error and retains draft and input");
        f.view.inputs.get("Allowed ground").text = "#example:unloaded_ground,example:unloaded_block";
        f.row("Set ground filter");
        check(f.session.error().isEmpty(), "Syntactically valid unloaded ground IDs clear errors");
        before = f.editor.brush();

        f.view.inputs.get("Allowed ground").text = String.join(",", Collections.nCopies(65, "minecraft:stone"));
        f.row("Set ground filter");
        check(f.editor.brush().equals(before) && f.session.error().startsWith("Invalid ground filter:"),
            "Oversized filter retains the brush and reports an error");
        f.editor.resetNavigation();
        check(f.editor.selectionRoute().endsWith("/true/null/false/false/false/false"),
            "Selection route resets");
        check(f.editor.brushRoute().contains("/0/false/false/filters:"), "Selection reset clears ground picker state");
        f.editor.resetGroundNavigation();
        check(f.editor.brushRoute().startsWith("-1/false/false/0/false/false/"),
            "Section reset clears ground navigation separately");
    }

    private static void detailDraft() {

        var ranged = TreeBrushSettings.Variant.defaults(TreeType.PICEA_SITCHENSIS).minHeight(12).maxHeight(21);
        var sample = new TreeDetailModel(ranged);
        check(sample.sampleSize(0) == 16, "Manual preview initially uses the midpoint");
        sample.manualSampleSize(21);
        check(sample.sampleSize(1) == 21 && sample.sampleSize(2) == 21,
            "Manual sample size remains fixed when changing seeds");
        sample.randomSampleSize(true);
        var sizes = new HashSet<Integer>();
        for (long seed = 0; seed < 100; seed++) {
            int size = sample.sampleSize(seed);
            check(size >= 12 && size <= 21 && size == sample.sampleSize(seed),
                "Random size is repeatable and inside the inclusive range");
            sizes.add(size);
        }

        check(sizes.size() > 1 && sizes.contains(12) && sizes.contains(21), "Random samples cover both bounds");
        check(sample.variant().equals(ranged), "Preview size never changes the saved variant");
        sample.randomSampleSize(false);
        check(sample.sampleSize(1) == 21, "Returning to manual mode retains the chosen size");
        sample.variant(ranged.maxHeight(18));
        check(sample.sampleSize(1) == 18, "Manual preview respects a narrowed authored range");
        try {
            sample.manualSampleSize(22);
            throw new AssertionError("Out-of-range sample accepted");
        }
        catch (IllegalArgumentException expected) {
            check(sample.sampleSize(1) == 18, "Invalid sample preserves the previous selection");
        }

        var original = TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_ROBUR).weight(73);
        var model = new TreeDetailModel(original);
        model.change(TreeDetailModel.Control.MIN_SIZE, 25);
        check(original.minHeight() != model.variant().minHeight() && model.variant().maxHeight() >= 25,
            "Detail edits are independent and retain coupled bounds");
        check(model.variant().weight() == 73 && model.variant().palette().equals(original.palette()),
            "Shape edits preserve weight and palette");
        var before = model.variant();
        try {
            model.change(TreeDetailModel.Control.TRUNK, Double.NaN);
            throw new AssertionError("Non-finite tree control accepted");
        }
        catch (IllegalArgumentException expected) {
            check(model.variant().equals(before), "Invalid detail edit preserves draft");
        }

        for (TreeType tree : List.of(TreeType.VANILLA_MEGA_JUNGLE, TreeType.VANILLA_MANGROVE,
            TreeType.SALIX_MYRTILLOIDES)) {
            check(new TreeDetailModel(TreeBrushSettings.Variant.defaults(tree)).controls().isEmpty(),
                "Fixed generators do not expose ineffective shape controls: " + tree);
        }

        Fixture f = new Fixture(List.of(TreePlacement.create()));
        f.configure();
        f.row("Add tree variant");
        check(f.view.treeChoice.test(model.variant()), "Detail variant can be added through the picker callback");
        check(f.editor.brush().settings(TreeBrushSettings.class).variants().getLast().equals(model.variant()),
            "Edited size and materials survive detail application");
    }

    private static void variants() {

        Fixture f = new Fixture(List.of(TreePlacement.create()));
        f.configure();
        f.row("Add tree variant");
        f.build();
        f.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        f.build();
        f.view.numbers.get("Selection weight").change.accept(73);
        Brush authored = f.editor.brush();
        f.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        f.build();
        f.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        check(f.editor.brush().equals(authored), "Reselecting the same generator preserves authored settings");
        f.build();
        f.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        f.view.cancelPicker();
        check(f.editor.brush().equals(authored), "Cancelling the catalogue preserves the brush");
        f.build();
        f.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        f.build();
        f.row(TreeNames.label(TreeType.COCOS_NUCIFERA));
        TreeBrushSettings settings = f.editor.brush().settings(TreeBrushSettings.class);
        TreeBrushSettings.Variant last = settings.variants().getLast();
        check(last.equals(TreeBrushSettings.Variant.defaults(TreeType.COCOS_NUCIFERA).weight(73)),
            "Changing generator resets its settings while retaining weight");
        f.build();
        f.row("Duplicate variant");
        check(f.editor.brush().settings(TreeBrushSettings.class).variants().getLast().equals(last),
            "Variant duplicate keeps values");
        f.build();
        f.row("Remove variant");
        check(f.editor.brush().settings(TreeBrushSettings.class).variants().equals(settings.variants()),
            "Variant removal targets the duplicate");
        f.build();
        check(f.editor.brushRoute().startsWith("-1/"), "Removing variant returns to variant list");
    }

    private static void limitsAndUnknown() {

        List<Brush> brushes = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            brushes.add(FallenTrees.create());
        }

        Fixture f = new Fixture(brushes);
        f.configure();
        check(!f.view.actions.get("Add brush").enabled && !f.view.actions.get("Duplicate").enabled,
            "Full recipe disables adding and duplication");
        JsonObject data = new JsonObject();
        data.addProperty("retained", 42);
        Brush unknown = new Brush("unknown", "Unknown", "example:unknown", true, null, data);
        Fixture u = new Fixture(List.of(unknown));
        u.configure();
        check(u.editor.brush().equals(unknown) && !u.view.actions.get("Restore settings").enabled
                && u.view.notes.stream().anyMatch(n -> n.startsWith("No dedicated settings editor")),
            "Unknown brush payload survives opening the editor");
    }

    private static void placementFilters() {

        Brush initial = FallenTrees.create().rename("Filtered logs").enabled(false)
            .target(BrushTarget.values()[1]).distribution(new BrushDistribution(5, 190, .7))
            .filters(new PlacementFilter(10, 80, 4, List.of("#minecraft:dirt")));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        f.row("Placement filters");
        f.build();
        f.view.numbers.get("Minimum Y").change.accept(100);
        check(f.editor.brush().distribution().filters().maxY() == 100, "Minimum raises the upper bound when needed");
        f.view.numbers.get("Maximum Y").change.accept(20);
        f.view.numbers.get("Maximum local step").change.accept(7);
        check(f.editor.brush().distribution().filters().equals(
                new PlacementFilter(20, 20, 7, List.of("#minecraft:dirt"))),
            "Successive callbacks update current filters and retain the ground list");
        f.view.numbers.get("Minimum Y").reset.run();
        f.view.numbers.get("Maximum Y").reset.run();
        f.view.numbers.get("Maximum local step").reset.run();
        check(f.editor.brush().distribution().filters().equals(
                new PlacementFilter(-2048, 2048, -1, List.of("#minecraft:dirt"))),
            "Individual resets retain ground entries");
        f.row("Advanced IDs / tags");
        f.build();
        f.view.inputs.get("Allowed ground").text = " #minecraft:dirt, , #minecraft:stone, #minecraft:dirt ";
        f.row("Set ground filter");
        check(f.editor.brush().distribution().filters().ground().equals(
                List.of("#minecraft:dirt", "#minecraft:stone", "#minecraft:dirt")),
            "Advanced parsing preserves order and duplicates while trimming empty entries");
        f.view.inputs.get("Allowed ground").text = String.join(",", Collections.nCopies(64, "#minecraft:dirt"));
        f.row("Set ground filter");
        f.build();
        check(!f.view.rows.containsKey("Add Allowed Ground Block"), "Picker action is hidden at the entry limit");
        f.row("Remove allowed ground entry");
        check(f.editor.brush().distribution().filters().ground().size() == 63, "Ground removal changes one entry");
        f.build();
        check(f.view.rows.containsKey("Add Allowed Ground Block"), "Picker action returns below the entry limit");
        f.row("Clear placement filters");
        check(f.editor.brush().equals(initial.filters(PlacementFilter.defaults())),
            "Clearing filters preserves identity, settings, target, enabled state and distribution");
        check(f.editor.brushRoute().startsWith("-1/false/false/0/false/true/"),
            "Clearing values doesn't close advanced mode");
        f.row("Hide placement filters");
        f.build();
        check(f.view.inputs.containsKey("Brush name") && f.editor.brushRoute().startsWith(
                "-1/false/false/0/false/false/"),
            "Hiding filters resets ground navigation and restores family controls");
        f.row("Placement filters");
        f.build();
        f.editor.resetNavigation();
        f.configure();
        check(f.view.rows.containsKey("Hide placement filters"), "Filter visibility survives recipe navigation");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Filter callbacks preserve unrelated authoring settings");
    }

    private static void groundPicker() {

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Fixture f = new Fixture(List.of(FallenTrees.create()));
        f.configure();
        f.row("Placement filters");
        f.build();
        f.row("Add Allowed Ground Block");
        check(f.editor.brushRoute().contains("/0/true/false/filters:"),
            "Opening ground picker updates the scroll route");
        f.build();
        f.view.inputs.get("Search blocks").change.accept("minecraft:stone");
        f.row("Search blocks");
        f.build();
        var labels = new ArrayList<>(f.view.rows.keySet().stream().filter(v -> v.endsWith(")")).toList());
        var sorted = new ArrayList<>(labels);
        sorted.sort(Comparator.comparing(v -> v.substring(0, v.lastIndexOf(" ("))));
        check(labels.equals(sorted) && !labels.isEmpty(), "Picker keeps display-name ordering and ID search");
        String stone = labels.stream().filter(v -> v.endsWith("(minecraft:stone)")).findFirst().orElseThrow();
        Runnable choose = f.view.rows.get(stone);
        choose.run();
        choose.run();
        check(f.editor.brush().distribution().filters().ground().equals(List.of("minecraft:stone")),
            "Picker rechecks current entries and doesn't append duplicates");
        check(f.editor.brushRoute().contains("/0/false/false/filters:"), "Selecting closes the ground picker");
        f.build();
        f.row("Add Allowed Ground Block");
        f.build();
        check(f.view.inputs.get("Search blocks").text.isEmpty() && !f.view.rows.containsKey(stone),
            "Reopening clears search and excludes already selected blocks");
        f.view.inputs.get("Search blocks").change.accept("unlikely_missing_block_name");
        f.row("Search blocks");
        f.build();
        check(f.view.rows.size() == 4, "An unmatched search retains only common and picker navigation actions");
        f.row("< Placement filters");
        f.build();
        f.row("Advanced IDs / tags");
        f.build();
        f.view.inputs.get("Allowed ground").text = String.join(",", Collections.nCopies(64, "#minecraft:dirt"));
        f.row("Set ground filter");
        choose.run();
        check(f.editor.brush().distribution().filters().ground().size() == 64,
            "An existing picker callback rechecks the current entry limit");
    }

    private static Fixture treeFixture(TreeType tree) {

        Brush brush = TreePlacement.create().withSettings(new TreeBrushSettings(4,
            List.of(TreeBrushSettings.Variant.defaults(tree))));
        Fixture f = new Fixture(List.of(brush));
        f.configure();
        return f;
    }

    private static void treeControls() {

        for (TreeType tree : TreeType.values()) {
            Fixture f = treeFixture(tree);
            boolean socotra = tree == TreeType.SOCOTRA;
            check(f.view.numbers.containsKey("Socotra site chance (%)") == socotra,
                "Only a single biome-targeted Socotra variant uses site chance");
            f.view.numbers.get("Patch scale").change.accept(120);
            f.view.numbers.get("Patch strength").change.accept(.7);
            f.view.numbers.get("Minimum trunk clearance").change.accept(9);
            String attempts = socotra ? "Socotra site chance (%)" : "Attempts / chunk";
            f.view.numbers.get(attempts).change.accept(25);
            Brush current = f.editor.brush();
            check(current.patchScale() == 120 && current.patchStrength() == .7
                    && current.attempts() == (socotra ? 25.0 / 6400 : 25)
                    && current.settings(TreeBrushSettings.class).spacing() == 9,
                "Distribution callbacks retain successive edits");
            f.view.numbers.get(attempts).reset.run();
            check(f.editor.brush().attempts() == (socotra ? 19.2 / 6400 : 8), "Attempt reset conversion");
            f.row("1. " + TreeNames.label(tree));
            f.build();
            boolean fixed = tree == TreeType.VANILLA_MEGA_JUNGLE || tree == TreeType.VANILLA_MANGROVE
                || tree == TreeType.SALIX_MYRTILLOIDES;
            check(f.view.numbers.containsKey("Minimum size") == !fixed
                && f.view.numbers.containsKey("Maximum size") == !fixed, "Size control visibility for " + tree);
            check(f.view.numbers.containsKey("Minimum root height") == tree.rootedOptions(), "Root controls");
            check(f.view.numbers.containsKey("Foliage amount") == tree.slenderOptions(), "Birch controls");
            check(f.view.numbers.containsKey("Lean amount") == (tree == TreeType.SLENDER_BIRCH_LEANING_LEAFIER),
                "Lean control is limited to the leaning birch");
            f.view.numbers.get("Selection weight").change.accept(71);
            if (!fixed) {
                f.view.numbers.get("Minimum size").change.accept(tree.mushroom() ? 16 : 20);
                f.view.numbers.get("Maximum size").change.accept(15);
                var variant = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst();
                check(variant.minHeight() == 15 && variant.maxHeight() == 15 && variant.weight() == 71,
                    "Size bounds follow each other without losing weight");
            }

            if (tree.rootedOptions()) {
                f.view.numbers.get("Branch length").change.accept(9);
                f.view.numbers.get("Minimum root height").change.accept(4);
                var roots = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst().roots();
                check(roots.branchLength() == 9 && roots.minRootHeight() == 4, "Root edits use current values");
                f.row("Independent root settings: ON");
                f.build();
                check(f.view.numbers.containsKey("Trunk proportion") && !f.view.numbers.containsKey("Branch length"),
                    "Disabling independent roots restores trunk controls");
            }

            if (tree.slenderOptions()) {
                f.view.numbers.get("Foliage amount").change.accept(.6);
                f.view.numbers.get("Branch frequency").change.accept(.8);
                var birch = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst().slender();
                check(birch.foliageAmount() == .6 && birch.branchFrequency() == .8, "Birch edits retain fractions");
            }

            check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
                "Tree edits preserve unrelated authoring settings");
            f.editor.resetNavigation();
            check(f.editor.brushRoute().startsWith("-1/false/false/0/false/false/"),
                "Navigation clears tree selection");
        }

        Fixture full = treeFixture(TreeType.QUERCUS_FALCATA);
        full.editor.brush(full.editor.brush().withSettings(new TreeBrushSettings(4,
            Collections.nCopies(64, TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_FALCATA)))));
        full.build();
        full.row("Add tree variant");
        full.build();
        full.row(TreeNames.label(TreeType.PINUS_MONTICOLA));
        check(full.editor.brush().settings(TreeBrushSettings.class).variants().size() == 64
            && full.editor.brushRoute().startsWith("-1/true/"), "Full variant list retains the add picker");
    }

    private static void treeMaterials() {

        Fixture f = treeFixture(TreeType.QUERCUS_FALCATA);
        f.row("1. " + TreeNames.label(TreeType.QUERCUS_FALCATA));
        f.build();
        String route = f.editor.brushRoute();
        f.row("Wood block: Palette default");
        f.build();
        check(!f.editor.brushRoute().equals(route), "Tree material picker has a separate scroll route");
        check(f.view.rows.keySet().stream().noneMatch(s -> s.endsWith("(minecraft:air)")
            || s.endsWith("(minecraft:water)") || s.endsWith("(minecraft:chest)")), "Unsafe materials aren't offered");
        f.view.inputs.get("Search blocks").change.accept("minecraft:oak_log");
        f.build();
        String oak = f.view.rows.keySet().stream().filter(
            s -> s.endsWith("(minecraft:oak_log)")).findFirst().orElseThrow();
        f.row(oak);
        f.build();
        f.row("Leaves block: Palette default");
        f.build();
        check(f.view.inputs.get("Search blocks").text.isEmpty(), "Opening another material picker clears search");
        String leaves = f.view.rows.keySet().stream().filter(
            s -> s.endsWith("(minecraft:oak_leaves)")).findFirst().orElseThrow();
        f.row(leaves);
        f.build();
        var variant = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst();
        f.row("Palette: " + variant.palette());
        f.build();
        var palette = TreePalette.forTree(TreeType.QUERCUS_FALCATA).getLast();
        f.row(palette.label());
        var changed = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst();
        check(changed.equals(variant.palette(palette.id())), "Palette changes preserve explicit materials");
        f.build();
        f.row("Wood block: minecraft:oak_log");
        f.build();
        f.row("Use palette default");
        changed = f.editor.brush().settings(TreeBrushSettings.class).variants().getFirst();
        check(changed.woodBlock() == null && changed.foliageBlock().equals("minecraft:oak_leaves"),
            "Resetting wood preserves foliage override");
    }

    private static void snowCoverageControls() {

        Brush initial = PatchBrushes.create("rtg:layer_cover");
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        f.view.rows.get("Mode: Scattered patches").run();
        f.build();
        check(!f.view.numbers.containsKey("Attempts / chunk"), "Coverage hides scattered controls");
        f.view.numbers.get("Snow coverage").change.accept(.9);
        f.view.numbers.get("Coverage patch scale").change.accept(32);
        var settings = f.editor.brush().settings(PatchSettings.class);
        check(settings.snowCoverage().enabled() && settings.snowCoverage().amount() == .9
            && settings.snowCoverage().scale() == 32, "Coverage controls retain both values");
        f.build();
        f.view.rows.get("Mode: Coverage").run();
        f.build();
        check(f.view.numbers.containsKey("Attempts / chunk")
                && f.editor.brush().settings(PatchSettings.class).samples() == initial.settings(
                PatchSettings.class).samples(),
            "Returning to scattered mode preserves its settings");
    }

    private static void patchControls() {

        for (String type : PatchBrushes.TYPES.keySet()) {
            Brush initial = PatchBrushes.create(type).rename("Patch test").enabled(false)
                .target(BrushTarget.values()[1]).filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
            Fixture f = new Fixture(List.of(initial));
            f.configure();
            f.view.numbers.get("Attempts / chunk").change.accept(7);
            f.view.numbers.get("Patch scale").change.accept(120);
            f.view.numbers.get("Patch strength").change.accept(.7);
            f.view.numbers.get("Scatter radius").change.accept(6);
            f.view.numbers.get("Candidates / attempt").change.accept(40);
            Brush edited = f.editor.brush();
            PatchSettings settings = edited.settings(PatchSettings.class);
            check(edited.attempts() == 7 && edited.patchScale() == 120 && edited.patchStrength() == .7
                && settings.spread() == 6 && settings.samples() == 40, "Patch edits retain previous edits: " + type);
            f.view.numbers.get("Attempts / chunk").reset.run();
            f.view.numbers.get("Patch scale").reset.run();
            f.view.numbers.get("Patch strength").reset.run();
            f.view.numbers.get("Scatter radius").reset.run();
            f.view.numbers.get("Candidates / attempt").reset.run();
            check(f.editor.brush().equals(initial),
                "Patch resets retain identity, target, filters and settings: " + type);
            for (String label : List.of("height / length", "layers added", "radius", "segments")) {
                if (f.view.numbers.containsKey("Minimum " + label)) {
                    f.view.numbers.get("Minimum " + label).change.accept(3);
                    f.view.numbers.get("Maximum " + label).change.accept(2);
                    settings = f.editor.brush().settings(PatchSettings.class);
                    check(settings.minSize() == 2 && settings.maxSize() == 2, "Patch size bounds track each other");
                }
            }

            check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
                "Patch edits preserve other authoring settings");
        }
    }

    private static String materialRow(Fixture f, String id) {

        return f.view.rows.keySet().stream().filter(s -> s.endsWith("(" + id + ")")).findFirst().orElseThrow();
    }

    private static void patchMaterials() {

        Fixture f = new Fixture(List.of(PatchBrushes.create("rtg:flowers")));
        f.configure();
        f.row("Add material");
        f.build();
        List<String> ids = PatchBrushes.materials("rtg:flowers");
        List<String> rows = new ArrayList<>();
        for (String id : ids) {
            rows.add(materialRow(f, id));
        }

        check(f.view.rows.keySet().stream().filter(rows::contains).toList().equals(rows), "Material registry order");
        String id = ids.getFirst();
        f.view.inputs.get("Search materials").change.accept("  " + id.toUpperCase(Locale.ROOT) + "  ");
        f.build();
        check(f.view.rows.containsKey(materialRow(f, id)), "Material search normalizes whitespace and case");
        f.action("Duplicate");
        f.build();
        check(!f.view.inputs.containsKey("Search materials") && sharedSearch(f).contains(id.toUpperCase(Locale.ROOT)),
            "Duplicating a brush closes its picker without clearing search");
        f.row("Add material");
        f.build();
        int count = f.editor.brush().settings(PatchSettings.class).variants().size();
        f.row(materialRow(f, id));
        var variants = f.editor.brush().settings(PatchSettings.class).variants();
        check(variants.size() == count + 1 && variants.getLast().equals(new WeightedBlock(id, 50)),
            "Adding a material permits duplicates and uses weight 50");
        f.build();
        f.row("Add material");
        f.build();
        check(f.view.inputs.get("Search materials").text.isEmpty(), "Opening the material picker clears search");
        var settings = f.editor.brush().settings(PatchSettings.class);
        f.editor.brush(
            f.editor.brush().withSettings(settings.variants(Collections.nCopies(64, new WeightedBlock(id, 20)))));
        f.row(materialRow(f, id));
        f.build();
        check(!f.view.inputs.containsKey("Search materials")
                && f.editor.brush().settings(PatchSettings.class).variants().size() == 64,
            "A full palette still closes the picker without adding");
        f.view.numbers.get(id + " weight").change.accept(31);
        variants = f.editor.brush().settings(PatchSettings.class).variants();
        check(variants.getFirst().weight() == 20 && variants.getLast().weight() == 31,
            "Weight callbacks retain their selected index");
        f.row("Remove " + id);
        check(f.editor.brush().settings(PatchSettings.class).variants().size() == 63, "Removal changes one entry");
        f.build();
        f.row("Add material");
        f.build();
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.inputs.containsKey("Search materials"), "Returning to the recipe closes the picker");
        f.row("Add material");
        f.build();
        f.action("Add brush");
        f.build();
        f.row("Fallen Trees");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings") && f.view.numbers.containsKey("Minimum length"),
            "Adding another family opens its settings without a stale picker");
    }

    private static void patchSpecialists() {

        Fixture crops = new Fixture(List.of(PatchBrushes.create("rtg:crops")));
        crops.configure();
        crops.view.numbers.get("Minimum crop age").change.accept(6);
        crops.view.numbers.get("Maximum crop age").change.accept(2);
        var options = crops.editor.brush().settings(PatchSettings.class).options();
        check(options.minAge() == 2 && options.maxAge() == 2, "Crop age bounds track each other");
        crops.view.numbers.get("Minimum crop age").reset.run();
        crops.view.numbers.get("Maximum crop age").reset.run();
        options = crops.editor.brush().settings(PatchSettings.class).options();
        check(
            options.minAge() == BrushOptions.defaults().minAge() && options.maxAge() == BrushOptions.defaults().maxAge(),
            "Option resets use shared option defaults");
        for (String type : List.of("rtg:sponges", "rtg:aquatic_vegetation")) {
            Fixture f = new Fixture(List.of(PatchBrushes.create(type)));
            f.configure();
            f.view.numbers.get("Minimum water depth").change.accept(40);
            f.view.numbers.get("Maximum water depth").change.accept(10);
            options = f.editor.brush().settings(PatchSettings.class).options();
            check(options.minDepth() == 10 && options.maxDepth() == 10, "Water depth bounds track each other");
            f.view.numbers.get("Maximum water depth").change.accept(128);
            check(f.editor.brush().settings(PatchSettings.class).options().maxDepth() == 128,
                "Ocean decoration depth reaches the bottom of the world");
        }

        for (String type : List.of("rtg:vines", "rtg:cobwebs")) {
            Fixture f = new Fixture(List.of(PatchBrushes.create(type)));
            f.configure();
            f.session.error("Previous error");
            f.view.numbers.get("Attachment search height").change.accept(20);
            f.view.inputs.get("Attachment filter").text = "  #minecraft:logs  ";
            f.row("Set attachment filter");
            options = f.editor.brush().settings(PatchSettings.class).options();
            check(options.attachment().equals("#minecraft:logs") && options.searchHeight() == 20
                && f.session.error().isEmpty(), "Attachment edits trim text, retain other edits and clear errors");
            Brush before = f.editor.brush();
            f.view.inputs.get("Attachment filter").text = "INVALID ID";
            f.row("Set attachment filter");
            check(f.editor.brush().equals(before) && f.session.error().startsWith("Invalid attachment filter:")
                    && f.view.inputs.get("Attachment filter").text.equals("INVALID ID"),
                "Malformed attachment reports an error and retains draft and input");
            for (String valid : List.of("#example:unloaded", "example:unloaded", "")) {
                f.view.inputs.get("Attachment filter").text = valid;
                f.row("Set attachment filter");
                check(f.session.error().isEmpty()
                        && f.editor.brush().settings(PatchSettings.class).options().attachment().equals(valid),
                    "Valid attachment syntax clears errors without requiring registry membership");
            }
        }

        Fixture cactus = new Fixture(List.of(PatchBrushes.create("rtg:cactus")));
        cactus.configure();
        var original = cactus.editor.brush().settings(PatchSettings.class).options();
        cactus.editor.brush(cactus.editor.brush().withSettings(cactus.editor.brush().settings(PatchSettings.class)
            .options(original.convertSoil(!original.convertSoil()))));
        String nextSoil = original.soil().equals("minecraft:sand") ? "minecraft:red_sand" : "minecraft:sand";
        cactus.row("Replacement soil: " + original.soil());
        check(cactus.editor.brush().settings(PatchSettings.class).options().convertSoil() != original.convertSoil()
                && cactus.editor.brush().settings(PatchSettings.class).options().soil().equals(nextSoil),
            "Replacement soil preserves the latest options");
        cactus.row("Replacement soil: " + original.soil());
        check(cactus.editor.brush().settings(PatchSettings.class).options().soil().equals(
                nextSoil.equals("minecraft:sand") ? "minecraft:red_sand" : "minecraft:sand")
                && cactus.editor.brush().settings(PatchSettings.class).options().convertSoil() != original.convertSoil(),
            "Repeated soil callback reads the current soil and options");
        Fixture boulder = new Fixture(List.of(PatchBrushes.create("rtg:boulders").rename("Rock").enabled(false)
            .target(BrushTarget.values()[1]).filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")))));
        boulder.configure();
        Brush initial = boulder.editor.brush();
        boulder.view.numbers.get("Chance: one in").change.accept(27);
        boulder.view.numbers.get("Attempts / chunk").change.accept(12);
        boulder.row("Restore old RTG boulder defaults");
        check(boulder.editor.brush().equals(initial), "Boulder restore keeps identity, target and filters");
    }

    private static void underwaterControls() {

        for (String type : UnderwaterBrushes.TYPES.keySet()) {
            Brush initial = UnderwaterBrushes.create(type).rename("Underwater test").enabled(false)
                .target(BrushTarget.values()[1]).filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
            Fixture f = new Fixture(List.of(initial));
            f.configure();
            boolean sized = !type.equals("rtg:river_seagrass") && !type.equals("rtg:river_debris");
            boolean rocks = type.equals("rtg:submerged_rocks") || type.equals("rtg:river_stones");
            check(f.view.numbers.containsKey("Minimum footprint / length") == sized,
                "Underwater size visibility: " + type);
            check(f.view.numbers.containsKey("Minimum rock height (half blocks)") == rocks,
                "Rock height visibility: " + type);
            f.view.numbers.get("Attempts / chunk").change.accept(7.25);
            f.view.numbers.get("Patch scale").change.accept(123.5);
            f.view.numbers.get("Patch strength").change.accept(.7);
            f.view.numbers.get("Scatter radius").change.accept(2.6);
            f.view.numbers.get("Samples / attempt").change.accept(11.4);
            f.view.numbers.get("Near-bank search radius (0: anywhere)").change.accept(7.6);
            f.view.numbers.get("Minimum water depth").change.accept(50);
            f.view.numbers.get("Maximum water depth").change.accept(20);
            UnderwaterSettings settings = f.editor.brush().settings(UnderwaterSettings.class);
            check(f.editor.brush().attempts() == 7.25 && f.editor.brush().patchScale() == 123.5
                    && f.editor.brush().patchStrength() == .7 && settings.spread() == 3 && settings.samples() == 11
                    && settings.bankReach() == 8 && settings.minDepth() == 20 && settings.maxDepth() == 20,
                "Underwater callbacks preserve successive edits, fractions and rounded dimensions");
            f.view.numbers.get("Maximum water depth").change.accept(128);
            check(f.editor.brush().settings(UnderwaterSettings.class).maxDepth() == 128,
                "Underwater brushes accept full ocean depth");
            for (String suffix : List.of("footprint / length", "rock height (half blocks)")) {
                if (f.view.numbers.containsKey("Minimum " + suffix)) {
                    f.view.numbers.get("Minimum " + suffix).change.accept(5);
                    f.view.numbers.get("Maximum " + suffix).change.accept(2);
                    settings = f.editor.brush().settings(UnderwaterSettings.class);
                    if (suffix.equals("footprint / length")) {
                        check(settings.minSize() == 2 && settings.maxSize() == 2,
                            "Underwater size bounds follow edits");
                    }
                    else {
                        check(settings.minHeight() == 2 && settings.maxHeight() == 2,
                            "Rock height bounds follow edits");
                    }
                }
            }

            for (var entry : f.view.numbers.entrySet()) {
                if (!entry.getKey().endsWith(" weight")) {
                    entry.getValue().reset.run();
                }
            }

            check(f.editor.brush().equals(initial),
                "Underwater resets restore defaults and preserve identity: " + type);
            check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
                "Underwater edits preserve unrelated authoring settings");
        }
    }

    private static void underwaterMaterials() {

        Fixture f = new Fixture(List.of(UnderwaterBrushes.create("rtg:submerged_logs")));
        f.configure();
        String closedRoute = f.editor.selectionRoute();
        f.row("Add material");
        f.build();
        String openRoute = f.editor.selectionRoute();
        check(!openRoute.equals(closedRoute), "Underwater picker affects the scroll route");
        List<String> expected = new ArrayList<>();
        for (var block : BuiltInRegistries.BLOCK) {
            expected.add(block.getName().getString() + " (" + BuiltInRegistries.BLOCK.getKey(block) + ")");
        }

        List<String> actual = new ArrayList<>(f.view.rows.keySet());
        actual.remove("Placement target: " + f.editor.brush().target().label);
        actual.remove("Placement filters");
        actual.remove("< Underwater settings");
        actual.remove("Search blocks");
        check(actual.equals(expected), "Underwater picker includes every registered block in registry order");
        f.view.inputs.get("Search blocks").change.accept("  MINECRAFT:OAK_LOG  ");
        f.build();
        check(f.view.rows.containsKey(materialRow(f, "minecraft:oak_log")),
            "Underwater search normalizes case and spacing");
        f.action("Duplicate");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Duplicate closes underwater picker");
        f.row("Add material");
        f.build();
        f.action("Restore settings");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Restore settings closes underwater picker");
        f.row("Add material");
        f.build();
        int size = f.editor.brush().settings(UnderwaterSettings.class).palette().size();
        f.row(materialRow(f, "minecraft:oak_log"));
        var palette = f.editor.brush().settings(UnderwaterSettings.class).palette();
        check(palette.size() == size + 1 && palette.getLast().equals(new WeightedBlock("minecraft:oak_log", 50)),
            "Underwater material addition uses weight 50 and permits duplicate blocks");
        f.build();
        f.row("Add material");
        f.build();
        check(f.view.inputs.get("Search blocks").text.isEmpty(), "Opening underwater picker clears search");
        var settings = f.editor.brush().settings(UnderwaterSettings.class);
        f.editor.brush(f.editor.brush().withSettings(settings.palette(Collections.nCopies(32,
            new WeightedBlock("minecraft:oak_log", 20)))));
        f.row(materialRow(f, "minecraft:oak_log"));
        f.build();
        check(!f.view.inputs.containsKey("Search blocks")
                && f.editor.brush().settings(UnderwaterSettings.class).palette().size() == 32,
            "At 32 entries material selection closes without adding");
        f.view.numbers.get("minecraft:oak_log weight").change.accept(31.6);
        palette = f.editor.brush().settings(UnderwaterSettings.class).palette();
        check(palette.getFirst().weight() == 20 && palette.getLast().weight() == 32,
            "Underwater weight edits retain their index and round values");
        f.view.numbers.get("minecraft:oak_log weight").reset.run();
        check(f.editor.brush().settings(UnderwaterSettings.class).palette().getLast().weight() == 50,
            "Underwater weight reset uses 50");
        f.row("Remove minecraft:oak_log");
        check(f.editor.brush().settings(UnderwaterSettings.class).palette().size() == 31, "Removes one palette entry");
        f.build();
        f.row("Add material");
        f.build();
        f.row("< Underwater settings");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Back closes underwater picker");
        f.row("Add material");
        f.build();
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Returning to recipe closes underwater picker");
        f.row("Add material");
        f.build();
        f.action("Add brush");
        f.build();
        f.row("Flowers");
        f.build();
        check(!f.view.inputs.containsKey("Search materials"), "Changing brush family closes shared picker");
        f.editor.resetNavigation();
        check(f.editor.selectionRoute().endsWith("/true/null/false/false/false/false"),
            "Navigation reset closes shared picker");
    }

    private static void icebergControls() {

        Brush initial = IcebergSettings.brush().rename("Ice test").enabled(false)
            .distribution(new BrushDistribution(7, 256, .15)).target(BrushTarget.values()[1])
            .filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        check(!f.view.numbers.containsKey("Attempts / chunk"), "Icebergs don't expose per-chunk attempts");
        f.view.numbers.get("Patch scale").change.accept(123.5);
        f.view.numbers.get("Patch strength").change.accept(.7);
        f.view.numbers.get("Minimum height above water").change.accept(80.6);
        var settings = f.editor.brush().settings(IcebergSettings.class);
        check(settings.minHeight() == 81 && settings.maxHeight() == 81, "Minimum height rounds and raises maximum");
        f.view.numbers.get("Maximum height above water").change.accept(40.4);
        f.view.numbers.get("Minimum width").change.accept(170.6);
        settings = f.editor.brush().settings(IcebergSettings.class);
        check(settings.minWidth() == 171 && settings.maxWidth() == 171, "Minimum width raises maximum");
        f.view.numbers.get("Maximum width").change.accept(90.4);
        f.view.numbers.get("Spacing between full-size footprints").change.accept(61.6);
        f.view.numbers.get("Minimum ocean depth").change.accept(22.6);
        f.view.numbers.get("Split crest chance").change.accept(.123);
        f.view.numbers.get("Edge roughness").change.accept(.234);
        f.view.numbers.get("Ordinary ice accent coverage").change.accept(.0456);
        f.view.numbers.get("Blue ice shading").change.accept(.567);
        f.view.numbers.get("Site occupancy").change.accept(.678);
        settings = f.editor.brush().settings(IcebergSettings.class);
        check(settings.minHeight() == 40 && settings.maxHeight() == 40 && settings.minWidth() == 90
                && settings.maxWidth() == 90 && settings.spacing() == 62 && settings.minOceanDepth() == 23,
            "Integer controls preserve successive edits and coupled bounds");
        check(settings.splitChance() == .123 && settings.roughness() == .234 && settings.detailCoverage() == .0456
            && settings.shading() == .567 && settings.siteChance() == .678, "Fractional controls retain precision");
        check(settings.minDepth() == 5 && settings.maxDepth() == 5 && f.editor.brush().attempts() == 7
                && f.editor.brush().patchScale() == 123.5 && f.editor.brush().patchStrength() == .7,
            "Iceberg edits preserve fixed underside and unrelated distribution values");
        for (NumberControl control : f.view.numbers.values()) {
            control.reset.run();
        }

        check(f.editor.brush().equals(initial), "Iceberg resets preserve identity, target, filters and attempts");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Iceberg edits preserve unrelated authoring settings");
    }

    private static void icebergMaterials() {

        Fixture f = new Fixture(List.of(IcebergSettings.brush()));
        f.configure();
        String route = f.editor.selectionRoute() + "/" + f.editor.brushRoute();
        String[] labels = {"Main ice: minecraft:packed_ice", "Shaded ice: minecraft:blue_ice", "Fine accent ice: minecraft:ice"};
        for (int i = 0; i < labels.length; i++) {
            f.row(labels[i]);
            f.build();
            check(!(f.editor.selectionRoute() + "/" + f.editor.brushRoute()).equals(route),
                "Iceberg picker has a separate scroll route");
            check(f.view.inputs.get("Search blocks").text.isEmpty(), "Each material selector clears search");
            List<String> expected = new ArrayList<>();
            for (var block : BuiltInRegistries.BLOCK) {
                expected.add(block.getName().getString() + " (" + BuiltInRegistries.BLOCK.getKey(block) + ")");
            }

            List<String> actual = new ArrayList<>(f.view.rows.keySet());
            actual.remove("Placement target: " + f.editor.brush().target().label);
            actual.remove("Placement filters");
            actual.remove("< Iceberg settings");
            actual.remove("Search blocks");
            check(actual.equals(expected), "Iceberg picker retains unfiltered registry order");
            f.view.inputs.get("Search blocks").change.accept("  MINECRAFT:STONE  ");
            f.build();
            var latest = f.editor.brush().settings(IcebergSettings.class).roughness(.72);
            f.editor.brush(f.editor.brush().withSettings(latest));
            f.row(materialRow(f, "minecraft:stone"));
            IcebergSettings wanted;
            if (i == 0) {
                wanted = latest.body("minecraft:stone");
            }
            else if (i == 1) {
                wanted = latest.accent("minecraft:stone");
            }
            else {
                wanted = latest.detail("minecraft:stone");
            }

            check(f.editor.brush().settings(IcebergSettings.class).equals(wanted),
                "Material selector changes only its component using current settings");
            f.build();
            check(!f.view.inputs.containsKey("Search blocks"), "Material selection closes the picker");
        }

        f.row("Main ice: minecraft:stone");
        f.build();
        f.view.inputs.get("Search blocks").change.accept("blue_ice");
        f.action("Duplicate");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Duplicate closes iceberg selector");
        check(sharedSearch(f).equals("blue_ice"), "Closing the selector preserves search text");
        f.row("Main ice: minecraft:stone");
        f.build();
        f.action("Restore settings");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Restore closes iceberg selector");
        f.row("Main ice: " + f.editor.brush().settings(IcebergSettings.class).body());
        f.build();
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks"), "Recipe navigation closes iceberg selector");
        f.row("Main ice: " + f.editor.brush().settings(IcebergSettings.class).body());
        f.build();
        f.editor.resetNavigation();
        f.configure();
        check(!f.view.inputs.containsKey("Search blocks"), "General navigation reset closes iceberg selector");
        f.row("Main ice: " + f.editor.brush().settings(IcebergSettings.class).body());
        f.build();
        f.row(materialRow(f, "minecraft:blue_ice"));
        check(f.editor.brush().settings(IcebergSettings.class).body().equals("minecraft:blue_ice"),
            "Reopened selector edits its chosen component");
        f.build();
        f.row("Main ice: minecraft:blue_ice");
        f.build();
        Brush before = f.editor.brush();
        f.row("< Iceberg settings");
        f.build();
        check(!f.view.inputs.containsKey("Search blocks") && f.editor.brush().equals(before),
            "Back closes the selector without changing the draft");
    }

    private static void slabControls() {

        Brush initial = SlabBoulders.create().rename("Slab test").enabled(false).target(BrushTarget.values()[1])
            .filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        NumberControl height = f.view.numbers.get("Minimum height");
        check(height.format.apply(1).equals("0.5") && height.format.apply(14).equals("7.0")
            && height.format.apply(2.6).equals("1.5"), "Slab height labels display rounded half-block units");
        check(f.view.numbers.get("Minimum width").format.apply(2.6).equals("3"), "Width labels use whole blocks");
        f.view.numbers.get("Attempts / chunk").change.accept(7.25);
        f.view.numbers.get("Patch scale").change.accept(123.5);
        f.view.numbers.get("Patch strength").change.accept(.73);
        height.change.accept(8.6);
        var settings = f.editor.brush().settings(SlabBoulderSettings.class);
        check(settings.minHeight() == 9 && settings.maxHeight() == 9, "Height edits round stored half-block counts");
        f.view.numbers.get("Maximum height").change.accept(3.4);
        f.view.numbers.get("Minimum width").change.accept(5.6);
        settings = f.editor.brush().settings(SlabBoulderSettings.class);
        check(settings.minWidth() == 6 && settings.maxWidth() == 6, "Minimum width raises maximum");
        f.view.numbers.get("Maximum width").change.accept(2.4);
        settings = f.editor.brush().settings(SlabBoulderSettings.class);
        check(settings.minHeight() == 3 && settings.maxHeight() == 3 && settings.minWidth() == 2
                && settings.maxWidth() == 2 && f.editor.brush().attempts() == 7.25
                && f.editor.brush().patchScale() == 123.5 && f.editor.brush().patchStrength() == .73,
            "Successive slab edits retain other values and couple bounds");
        for (var entry : f.view.numbers.entrySet()) {
            if (!entry.getKey().endsWith(" weight")) {
                entry.getValue().reset.run();
            }
        }

        check(f.editor.brush().equals(initial), "Slab resets preserve identity, palette, target and filters");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Slab edits preserve unrelated authoring settings");
    }

    private static void slabMaterials() {

        Fixture f = new Fixture(List.of(SlabBoulders.create()));
        f.configure();
        String closedRoute = f.editor.selectionRoute();
        f.row("Add slab material");
        f.build();
        check(!f.editor.selectionRoute().equals(closedRoute), "Slab picker affects scroll route");
        check(!f.view.inputs.containsKey("Search blocks") && !f.view.inputs.containsKey("Search materials"),
            "Slab picker has no search field");
        List<String> expected = new ArrayList<>();
        for (var block : BuiltInRegistries.BLOCK) {
            if (block instanceof SlabBlock) {
                expected.add(BuiltInRegistries.BLOCK.getKey(block).toString());
            }
        }

        Collections.sort(expected);
        List<String> actual = new ArrayList<>(f.view.rows.keySet());
        actual.remove("Placement target: " + f.editor.brush().target().label);
        actual.remove("Placement filters");
        actual.remove("< Brush settings");
        actual.remove("Search blocks");
        check(actual.equals(expected), "Slab picker lists only registered slabs in ID order");
        f.action("Duplicate");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Duplicate closes slab picker");
        f.row("Add slab material");
        f.build();
        f.action("Restore settings");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Restore closes slab picker");
        f.row("Add slab material");
        f.build();
        f.row("minecraft:cobblestone_slab");
        var palette = f.editor.brush().settings(SlabBoulderSettings.class).palette();
        check(palette.size() == 3 && palette.getLast().equals(new WeightedBlock("minecraft:cobblestone_slab", 50)),
            "Slab additions permit duplicates with weight 50");
        f.build();
        f.view.numbers.get("minecraft:cobblestone_slab weight").change.accept(31.6);
        palette = f.editor.brush().settings(SlabBoulderSettings.class).palette();
        check(palette.getFirst().weight() == 75 && palette.getLast().weight() == 32,
            "Weight callback retains its palette index and rounds");
        f.view.numbers.get("minecraft:cobblestone_slab weight").reset.run();
        check(f.editor.brush().settings(SlabBoulderSettings.class).palette().getLast().weight() == 50,
            "Individual weight reset differs from starting palette weights");
        f.row("Remove minecraft:cobblestone_slab");
        check(f.editor.brush().settings(SlabBoulderSettings.class).palette().size() == 2, "Removes one palette entry");
        f.build();
        f.row("Add slab material");
        f.build();
        var settings = f.editor.brush().settings(SlabBoulderSettings.class);
        f.editor.brush(f.editor.brush().withSettings(settings.palette(Collections.nCopies(64,
            new WeightedBlock("minecraft:cobblestone_slab", 20)))));
        f.row("minecraft:stone_slab");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings")
                && f.editor.brush().settings(SlabBoulderSettings.class).palette().size() == 64,
            "Full slab palette closes picker without appending");
        f.row("Add slab material");
        f.build();
        Brush before = f.editor.brush();
        f.row("< Brush settings");
        f.build();
        check(f.editor.brush().equals(before) && !f.view.rows.containsKey("< Brush settings"),
            "Back closes without edits");
        f.row("Add slab material");
        f.build();
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Recipe navigation closes slab picker");
        Fixture shared = new Fixture(List.of(PatchBrushes.create("rtg:flowers")));
        shared.configure();
        shared.row("Add material");
        shared.build();
        shared.view.inputs.get("Search materials").change.accept("stone");
        shared.action("Add brush");
        shared.build();
        shared.row("Slab Boulders");
        shared.build();
        check(!shared.view.rows.containsKey("< Brush settings"), "Adding slabs closes shared picker");
        shared.action("Add brush");
        shared.build();
        shared.row(UnderwaterBrushes.TYPES.get("rtg:submerged_logs"));
        shared.build();
        check(sharedSearch(shared).equals("stone"), "Slab picker leaves shared search untouched");
        shared.editor.resetNavigation();
        check(shared.editor.selectionRoute().endsWith("/true/null/false/false/false/false"),
            "General navigation clears picker flag");
    }

    private static void fallenTreeControls() {

        Brush initial = FallenTrees.create().rename("Fallen test").enabled(false).target(BrushTarget.values()[1])
            .filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        check(f.view.numbers.get("Minimum length").format.apply(3.6).equals("4"),
            "Fallen-tree lengths display rounded whole blocks");
        f.view.numbers.get("Attempts / chunk").change.accept(7.25);
        f.view.numbers.get("Patch scale").change.accept(123.5);
        f.view.numbers.get("Patch strength").change.accept(.73);
        f.view.numbers.get("Minimum length").change.accept(10.6);
        var settings = f.editor.brush().settings(FallenTreeSettings.class);
        check(settings.minLength() == 11 && settings.maxLength() == 11, "Minimum raises maximum length");
        f.view.numbers.get("Maximum length").change.accept(2.4);
        settings = f.editor.brush().settings(FallenTreeSettings.class);
        check(settings.minLength() == 2 && settings.maxLength() == 2, "Maximum lowers minimum length");
        f.view.numbers.get("Minimum length").reset.run();
        settings = f.editor.brush().settings(FallenTreeSettings.class);
        check(settings.minLength() == 3 && settings.maxLength() == 3, "Minimum reset raises maximum when necessary");
        f.view.numbers.get("Minimum length").change.accept(16);
        f.view.numbers.get("Maximum length").reset.run();
        settings = f.editor.brush().settings(FallenTreeSettings.class);
        check(settings.minLength() == 7 && settings.maxLength() == 7, "Maximum reset lowers minimum when necessary");
        check(f.editor.brush().attempts() == 7.25 && f.editor.brush().patchScale() == 123.5
            && f.editor.brush().patchStrength() == .73, "Length edits preserve latest distribution");
        for (var entry : f.view.numbers.entrySet()) {
            if (!entry.getKey().endsWith(" weight")) {
                entry.getValue().reset.run();
            }
        }

        check(f.editor.brush().equals(initial), "Fallen-tree resets preserve identity, variants, target and filters");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Fallen-tree edits preserve unrelated authoring settings");
    }

    private static void fallenTreeMaterials() {

        // Standalone checks don't load datapack tags. Restore every holder after this fixture.
        try {
            var bind = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
            bind.setAccessible(true);
            var blocks = List.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG, Blocks.STRIPPED_OAK_LOG,
                Blocks.OAK_WOOD, Blocks.CRIMSON_HYPHAE, Blocks.STONE);
            List<List<TagKey<Block>>> tags = new ArrayList<>();
            for (var block : blocks) {
                tags.add(block.builtInRegistryHolder().tags().toList());
            }

            try {
                for (var block : blocks) {
                    bind.invoke(block.builtInRegistryHolder(), List.of(BlockTags.LOGS));
                }

                fallenTreeTaggedMaterials();
            }
            finally {
                for (int i = 0; i < blocks.size(); i++) {
                    bind.invoke(blocks.get(i).builtInRegistryHolder(), tags.get(i));
                }
            }
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Cannot prepare fallen-tree tag fixture", exception);
        }
    }

    private static void fallenTreeTaggedMaterials() {

        Fixture f = new Fixture(List.of(FallenTrees.create()));
        f.configure();
        String route = f.editor.selectionRoute();
        f.row("Add block variant");
        f.build();
        check(!f.editor.selectionRoute().equals(route), "Fallen-tree picker affects scroll route");
        check(f.view.inputs.containsKey("Search blocks"), "Fallen-tree picker supports search");
        List<String> expected = new ArrayList<>();
        for (var block : BuiltInRegistries.BLOCK) {
            var state = block.defaultBlockState();
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            if (FallenTrees.acceptsMaterial(state)) {
                expected.add(id);
            }
        }

        List<String> actual = new ArrayList<>(f.view.rows.keySet());
        actual.remove("Placement target: " + f.editor.brush().target().label);
        actual.remove("Placement filters");
        actual.remove("< Brush settings");
        actual.remove("Search blocks");
        check(actual.equals(expected), "Fallen-tree picker includes eligible blocks in registry order");
        check(actual.contains("minecraft:oak_log") && actual.contains("minecraft:birch_log")
                && actual.contains("minecraft:stripped_oak_log") && actual.contains("minecraft:oak_wood")
                && actual.contains("minecraft:crimson_hyphae") && actual.contains("minecraft:stone")
                && actual.contains("minecraft:magma_block") && !actual.contains("minecraft:water"),
            "Picker includes stripped timber and non-axis materials while excluding fluids");

        f.action("Duplicate");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Duplicate closes fallen-tree picker");
        f.row("Add block variant");
        f.build();
        f.action("Restore settings");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Restore closes fallen-tree picker");
        f.row("Add block variant");
        f.build();
        f.row("minecraft:oak_log");
        var variants = f.editor.brush().settings(FallenTreeSettings.class).variants();
        check(variants.size() == 3 && variants.getLast().equals(new WeightedBlock("minecraft:oak_log", 50)),
            "Duplicate log variants are added with weight 50");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Choosing a log closes picker");
        f.view.numbers.get("minecraft:oak_log weight").change.accept(31.6);
        variants = f.editor.brush().settings(FallenTreeSettings.class).variants();
        check(variants.getFirst().weight() == 50 && variants.getLast().weight() == 32,
            "Weight edits round and target the captured variant index");
        f.view.numbers.get("minecraft:oak_log weight").reset.run();
        check(f.editor.brush().settings(FallenTreeSettings.class).variants().getLast().weight() == 50,
            "Variant weight resets to 50");
        f.row("Remove minecraft:oak_log");
        f.build();
        f.view.numbers.get("minecraft:oak_log weight").change.accept(0);
        f.view.numbers.get("minecraft:birch_log weight").change.accept(0);
        for (var variant : f.editor.brush().settings(FallenTreeSettings.class).variants()) {
            check(variant.weight() == 0, "All-zero variants remain valid");
        }

        f.row("Remove minecraft:oak_log");
        f.build();
        f.row("Remove minecraft:birch_log");
        check(f.editor.brush().settings(FallenTreeSettings.class).variants().isEmpty(), "Empty variants remain valid");
        f.build();
        f.row("Add block variant");
        f.build();
        var settings = f.editor.brush().settings(FallenTreeSettings.class);
        f.editor.brush(f.editor.brush().withSettings(new FallenTreeSettings(settings.minLength(), settings.maxLength(),
            Collections.nCopies(64, new WeightedBlock("minecraft:oak_log", 20)))));
        Brush before = f.editor.brush();
        f.row("minecraft:birch_log");
        f.build();
        check(f.editor.brush().equals(before) && !f.view.rows.containsKey("< Brush settings"),
            "Full fallen-tree variants close picker without changing brush");
        f.row("Add block variant");
        f.build();
        f.row("< Brush settings");
        f.build();
        check(f.editor.brush().equals(before) && !f.view.rows.containsKey("< Brush settings"),
            "Back closes without edits");
        f.row("Add block variant");
        f.build();
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.rows.containsKey("< Brush settings"), "Recipe navigation closes fallen-tree picker");
        Fixture shared = new Fixture(List.of(PatchBrushes.create("rtg:flowers")));
        shared.configure();
        shared.row("Add material");
        shared.build();
        shared.view.inputs.get("Search materials").change.accept("stone");
        shared.action("Add brush");
        shared.build();
        shared.row("Fallen Trees");
        shared.build();
        check(!shared.view.rows.containsKey("< Brush settings"), "Adding fallen trees closes shared picker");
        shared.action("Add brush");
        shared.build();
        shared.row(UnderwaterBrushes.TYPES.get("rtg:submerged_logs"));
        shared.build();
        check(sharedSearch(shared).equals("stone"), "Fallen trees preserve shared search");
        shared.editor.resetNavigation();
        check(shared.editor.selectionRoute().endsWith("/true/null/false/false/false/false"),
            "Navigation resets shared picker");
    }

    private static void shrubControls() {

        Brush initial = Shrubs.create().rename("Shrub test").enabled(false).target(BrushTarget.values()[1])
            .filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
        Fixture f = new Fixture(List.of(initial));
        f.configure();
        check(f.view.numbers.get("Minimum height").format.apply(2.6).equals("3"), "Shrub dimensions round for display");
        f.view.numbers.get("Attempts / chunk").change.accept(7.25);
        f.view.numbers.get("Patch scale").change.accept(123.5);
        f.view.numbers.get("Patch strength").change.accept(.73);
        f.view.numbers.get("Minimum height").change.accept(3.6);
        var settings = f.editor.brush().settings(ShrubSettings.class);
        check(settings.minHeight() == 4 && settings.maxHeight() == 4, "Minimum height raises maximum");
        f.view.numbers.get("Maximum height").change.accept(1.4);
        f.view.numbers.get("Minimum diameter").change.accept(6.6);
        settings = f.editor.brush().settings(ShrubSettings.class);
        check(settings.minHeight() == 1 && settings.maxHeight() == 1
            && settings.minDiameter() == 7 && settings.maxDiameter() == 7, "Shrub bounds stay ordered");
        f.view.numbers.get("Maximum diameter").change.accept(3.4);
        f.view.numbers.get("Extra clearance").change.accept(2.6);
        settings = f.editor.brush().settings(ShrubSettings.class);
        check(settings.minDiameter() == 3 && settings.maxDiameter() == 3 && settings.spacing() == 3,
            "Diameter and clearance edits round independently");
        f.view.numbers.get("Minimum height").change.accept(4);
        f.view.numbers.get("Maximum height").reset.run();
        f.view.numbers.get("Minimum diameter").change.accept(7);
        f.view.numbers.get("Maximum diameter").reset.run();
        settings = f.editor.brush().settings(ShrubSettings.class);
        check(settings.minHeight() == 2 && settings.maxHeight() == 2
            && settings.minDiameter() == 5 && settings.maxDiameter() == 5, "Resets adjust paired bounds");
        check(f.editor.brush().attempts() == 7.25 && f.editor.brush().patchScale() == 123.5
            && f.editor.brush().patchStrength() == .73, "Shrub callbacks retain latest distribution");
        for (var entry : f.view.numbers.entrySet()) {
            if (!entry.getKey().endsWith(" weight")) {
                entry.getValue().reset.run();
            }
        }

        check(f.editor.brush().equals(initial), "Shrub resets preserve identity, palette, target and filters");
        f.row("Add material pair");
        f.build();
        check(f.editor.brush().settings(ShrubSettings.class).variants().getLast()
                .equals(new ShrubSettings.Palette("minecraft:oak_log", "minecraft:oak_leaves", 50)),
            "Adding permits duplicate oak pairs with weight 50");
        f.view.numbers.get("Pair 3 weight").change.accept(31.6);
        var pairs = f.editor.brush().settings(ShrubSettings.class).variants();
        check(pairs.getFirst().weight() == 50 && pairs.getLast().weight() == 32, "Weight edits target their pair");
        f.view.numbers.get("Pair 3 weight").reset.run();
        check(f.editor.brush().settings(ShrubSettings.class).variants().getLast().weight() == 50, "Pair weight reset");
        for (int i = 1; i <= 3; i++) {
            f.view.numbers.get("Pair " + i + " weight").change.accept(0);
        }

        for (var pair : f.editor.brush().settings(ShrubSettings.class).variants()) {
            check(pair.weight() == 0, "Zero weights remain valid");
        }

        for (int i = 3; i >= 1; i--) {
            f.row("Remove pair " + i);
            f.build();
        }

        check(f.editor.brush().settings(ShrubSettings.class).variants().isEmpty(), "All pairs can be removed");
        settings = f.editor.brush().settings(ShrubSettings.class);
        f.editor.brush(f.editor.brush().withSettings(settings.variants(Collections.nCopies(64,
            new ShrubSettings.Palette("minecraft:birch_log", "minecraft:birch_leaves", 20)))));
        Brush before = f.editor.brush();
        f.row("Add material pair");
        check(f.editor.brush().equals(before), "Pair limit preserves the current brush");
        check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
            "Shrub editing preserves unrelated authoring settings");
    }

    private static void shrubMaterials() {

        // Standalone checks need scoped tags to exercise both material pickers.
        try {
            var bind = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
            bind.setAccessible(true);
            var blocks = List.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG, Blocks.STRIPPED_OAK_LOG, Blocks.OAK_WOOD,
                Blocks.CRIMSON_HYPHAE, Blocks.STONE, Blocks.OAK_LEAVES, Blocks.BIRCH_LEAVES);
            List<List<TagKey<Block>>> tags = new ArrayList<>();
            for (var block : blocks) {
                tags.add(block.builtInRegistryHolder().tags().toList());
            }

            try {
                for (int i = 0; i < blocks.size(); i++) {
                    bind.invoke(blocks.get(i).builtInRegistryHolder(),
                        List.of(i < 6 ? BlockTags.LOGS : BlockTags.LEAVES));
                }

                shrubTaggedMaterials();
            }
            finally {
                for (int i = 0; i < blocks.size(); i++) {
                    bind.invoke(blocks.get(i).builtInRegistryHolder(), tags.get(i));
                }
            }
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Cannot prepare shrub tag fixture", exception);
        }
    }

    private static void shrubTaggedMaterials() {

        Fixture f = new Fixture(List.of(Shrubs.create()));
        f.configure();
        String route = f.editor.selectionRoute() + "/" + f.editor.brushRoute();
        f.row("Wood: minecraft:oak_log");
        f.build();
        check(!(f.editor.selectionRoute() + "/" + f.editor.brushRoute()).equals(route),
            "Shrub picker has a separate scroll route");
        for (boolean leaves : List.of(false, true)) {
            List<String> expected = new ArrayList<>();
            for (var block : BuiltInRegistries.BLOCK) {
                var state = block.defaultBlockState();
                String id = BuiltInRegistries.BLOCK.getKey(block).toString();
                boolean eligible = state.is(BlockTags.LEAVES);
                if (!leaves) {
                    eligible = state.is(BlockTags.LOGS) && !id.contains("stripped")
                        && state.hasProperty(RotatedPillarBlock.AXIS);
                }

                if (eligible) {
                    expected.add(id);
                }
            }

            List<String> actual = new ArrayList<>(f.view.rows.keySet());
            actual.remove("Placement target: " + f.editor.brush().target().label);
            actual.remove("Placement filters");
            actual.remove("< Shrub settings");
            check(actual.equals(expected), "Shrub material eligibility and registry order");
            check(!f.view.inputs.containsKey("Search blocks"), "Shrub picker has no search field");
            if (!leaves) {
                check(actual.contains("minecraft:oak_wood") && actual.contains("minecraft:crimson_hyphae")
                        && !actual.contains("minecraft:stripped_oak_log") && !actual.contains("minecraft:stone"),
                    "Wood picker permits wood and hyphae but excludes stripped and axisless blocks");
                f.row("minecraft:oak_wood");
                f.build();
                var pair = f.editor.brush().settings(ShrubSettings.class).variants().getFirst();
                check(pair.equals(new ShrubSettings.Palette("minecraft:oak_wood", "minecraft:oak_leaves", 50)),
                    "Wood choice preserves leaves and weight");
                f.row("Leaves: minecraft:oak_leaves");
                f.build();
            }
        }

        f.row("minecraft:birch_leaves");
        f.build();
        check(f.editor.brush().settings(ShrubSettings.class).variants().getFirst()
                .equals(new ShrubSettings.Palette("minecraft:oak_wood", "minecraft:birch_leaves", 50)),
            "Leaf choice preserves wood and weight");
        f.row("Wood: minecraft:oak_wood");
        f.build();
        Brush before = f.editor.brush();
        f.row("< Shrub settings");
        f.build();
        check(f.editor.brush().equals(before) && !f.view.rows.containsKey("< Shrub settings"),
            "Back closes shrub picker without edits");
        f.row("Wood: minecraft:oak_wood");
        f.build();
        f.action("Duplicate");
        f.build();
        check(!f.view.rows.containsKey("< Shrub settings"), "Duplicate closes shrub picker");
        f.row("Wood: minecraft:oak_wood");
        f.build();
        f.action("Restore settings");
        f.build();
        check(!f.view.rows.containsKey("< Shrub settings"), "Restore closes shrub picker");
        f.row("Leaves: minecraft:oak_leaves");
        f.build();
        f.action("Add brush");
        f.build();
        f.row("Shrubs");
        f.build();
        check(!f.view.rows.containsKey("< Shrub settings") && f.view.rows.containsKey("Wood: minecraft:oak_log"),
            "Adding a shrub starts at its settings");
        f.action("< Recipe");
        f.build();
        f.action("Configure");
        f.build();
        check(!f.view.rows.containsKey("< Shrub settings"), "Recipe navigation closes shrub picker");
        f.row("Wood: minecraft:oak_log");
        f.build();
        f.editor.resetNavigation();
        f.configure();
        check(!f.view.rows.containsKey("< Shrub settings"), "General reset closes shrub picker");

        // Keep the existing cross-editor reset, including tree material selection.
        try {
            var field = RecipeEditor.class.getDeclaredField("brushEditor");
            field.setAccessible(true);
            Object coordinator = field.get(f.editor);
            var treeField = BrushEditor.class.getDeclaredField("treeBrushEditor");
            treeField.setAccessible(true);
            Object tree = treeField.get(coordinator);
            var selection = TreeBrushEditor.class.getDeclaredField("treeVariant");
            selection.setAccessible(true);
            for (boolean choose : List.of(false, true)) {
                f.row("Wood: " + f.editor.brush().settings(ShrubSettings.class).variants().getFirst().wood());
                f.build();
                selection.setInt(tree, 2);
                if (choose) {
                    f.row("minecraft:oak_log");
                }
                else {
                    f.row("< Shrub settings");
                }

                f.build();
                check(selection.getInt(tree) == -1, "Closing shrubs resets tree selection");
            }
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Cannot check tree selection reset", exception);
        }
    }

    private static void commonBrushControls() {

        List<Brush> families = List.of(FallenTrees.create(), Shrubs.create(), SlabBoulders.create(),
            IcebergSettings.brush(), TreePlacement.create(), PatchBrushes.create("rtg:flowers"),
            UnderwaterBrushes.create("rtg:submerged_logs"),
            new Brush("unknown-common", "Unknown", "example:unknown", false, null, new JsonObject()));
        for (Brush family : families) {
            Brush initial = family.rename("Common controls").enabled(false)
                .filters(new PlacementFilter(10, 90, 3, List.of("#minecraft:dirt")));
            Fixture f = new Fixture(List.of(initial));
            f.configure();
            BrushTarget[] targets = {BrushTarget.BIOME, BrushTarget.BANKS, BrushTarget.LUSH_BANKS,
                BrushTarget.SANDY_BANKS, BrushTarget.BIOME};
            for (int i = 1; i < targets.length; i++) {
                f.row("Placement target: " + targets[i - 1].label);
                check(f.editor.brush().equals(initial.target(targets[i])),
                    "Target cycles in order without changing other brush data: " + family.type());
                f.build();
            }

            f.view.inputs.get("Brush name").change.accept("Renamed brush");
            f.view.inputs.get("Brush name").change.accept(" ");
            check(f.editor.brush().equals(initial.rename("Renamed brush")),
                "Common name control preserves other data and rejects blanks");
            f.row("Placement filters");
            f.view.notes.clear();
            f.build();
            check(f.view.rows.containsKey("Hide placement filters")
                    && f.view.rows.containsKey("Placement target: " + BrushTarget.BIOME.label)
                    && !f.view.inputs.containsKey("Brush name")
                    && f.view.numbers.keySet().equals(Set.of("Minimum Y", "Maximum Y", "Maximum local step")),
                "Filters replace name and family controls while retaining common navigation");
            for (String note : f.view.notes) {
                check(!note.startsWith("Attempts choose painted bank positions") && !note.startsWith(
                        "No dedicated settings editor"),
                    "Filters take precedence over bank guidance and unsupported-type warnings");
            }

            f.row("Placement target: " + BrushTarget.BIOME.label);
            check(f.editor.brush().equals(initial.rename("Renamed brush").target(BrushTarget.BANKS)),
                "Target remains editable while filters are open");
            f.build();
            f.row("Hide placement filters");
            f.view.notes.clear();
            f.build();
            check(f.view.inputs.containsKey("Brush name") && f.view.rows.containsKey("Placement filters")
                    && !f.view.numbers.containsKey("Minimum Y"),
                "Hiding filters restores the ordinary editor");
            check(f.view.notes.stream().anyMatch(n -> n.startsWith("Attempts choose painted bank positions")),
                "Bank guidance returns outside the filter editor");
            if (family.type().equals("example:unknown")) {
                check(f.view.notes.contains(
                        "No dedicated settings editor for this brush type. Its data is preserved: example:unknown"),
                    "Unsupported editor warning makes no claim about execution");
            }

            check(f.session.draft().withDecorations(f.original.decorations()).equals(f.original),
                "Common controls preserve unrelated authoring settings");
        }
    }

    private static String sharedSearch(Fixture f) {

        try {
            var editor = RecipeEditor.class.getDeclaredField("brushEditor");
            editor.setAccessible(true);
            var picker = BrushEditor.class.getDeclaredField("materialPicker");
            picker.setAccessible(true);
            return ((BrushMaterialPickerState) picker.get(editor.get(f.editor))).search;
        }
        catch (ReflectiveOperationException exception) {
            throw new AssertionError("Cannot inspect shared search", exception);
        }
    }

    private static void pickerRoutes() {

        Fixture shrub = new Fixture(List.of(Shrubs.create()));
        shrub.configure();
        String settings = shrub.route();
        shrub.row("Wood: minecraft:oak_log");
        check(shrub.view.rememberedRoute.equals(settings) && !shrub.route().equals(settings),
            "Shrub opening saves settings route before selecting a picker");
        shrub.build();
        String wood = shrub.route();
        shrub.row("< Shrub settings");
        check(shrub.view.rememberedRoute.equals(wood) && shrub.route().equals(settings),
            "Shrub Back saves picker route and restores settings identity");
        shrub.build();
        shrub.row("Leaves: minecraft:oak_leaves");
        check(!shrub.route().equals(wood), "Shrub wood and leaves have distinct routes");

        Fixture ice = new Fixture(List.of(IcebergSettings.brush()));
        ice.configure();
        settings = ice.route();
        var defaults = ice.editor.brush().settings(IcebergSettings.class);
        Set<String> slots = new HashSet<>();
        for (String label : List.of("Main ice: " + defaults.body(), "Shaded ice: " + defaults.accent(),
            "Fine accent ice: " + defaults.detail())) {
            ice.row(label);
            check(ice.view.rememberedRoute.equals(settings) && slots.add(ice.route()),
                "Each iceberg material has a distinct route and remembers settings");
            ice.build();
            String picker = ice.route();
            ice.view.inputs.get("Search blocks").change.accept("stone");
            check(ice.route().equals(picker), "Search text doesn't create scroll routes");
            ice.row("< Iceberg settings");
            check(ice.view.rememberedRoute.equals(picker) && ice.route().equals(settings),
                "Iceberg Back saves the outgoing picker route");
            ice.build();
        }

        Fixture tree = treeFixture(TreeType.QUERCUS_FALCATA);
        tree.row("1. " + TreeNames.label(TreeType.QUERCUS_FALCATA));
        tree.build();
        settings = tree.route();
        tree.row("Wood block: Palette default");
        check(tree.view.rememberedRoute.equals(settings), "Tree picker remembers variant settings");
        tree.build();
        wood = tree.route();
        tree.row("< Variant settings");
        check(tree.view.rememberedRoute.equals(wood) && tree.route().equals(settings),
            "Tree picker Back restores variant route");
        tree.build();
        tree.row("Leaves block: Palette default");
        check(!tree.route().equals(wood), "Tree wood and leaves routes differ");

        Fixture filters = new Fixture(List.of(FallenTrees.create()));
        filters.configure();
        settings = filters.route();
        filters.row("Placement filters");
        String filter = filters.route();
        check(filters.view.rememberedRoute.equals(settings) && !filter.equals(settings),
            "Filter view saves outgoing settings route");
        filters.build();
        filters.row("Hide placement filters");
        check(filters.view.rememberedRoute.equals(filter) && filters.route().equals(settings),
            "Hiding filters restores settings route");
    }

    private static final class Fixture {

        final WorkbenchEditingSession session = new WorkbenchEditingSession();
        final View view = new View();
        final RegionalEditor regional = new RegionalEditor(session, view);
        final RecipeEditor editor = new RecipeEditor(session, view);
        final GenerationSettings original;

        Fixture(List<Brush> brushes) {

            view.route = this::route;
            original = GenerationSettings.completePreset().withDecorations(
                GenerationSettings.completePreset().decorations().with("minecraft:forest",
                    BiomeRecipe.empty().brushes(brushes)));
            session.load(new WorkbenchEditingSession.Source() {
                @Override
                public long seed() {

                    return 42;
                }

                @Override
                public GenerationSettings draft(long seed) {

                    return original;
                }

                @Override
                public GenerationSettings applied() {

                    return GenerationSettings.completePreset();
                }
            });
        }

        String route() {

            return editor.selectionRoute() + "/" + editor.brushRoute();
        }

        BiomeRecipe recipe() {

            return session.draft().decorations().recipe("minecraft:forest");
        }

        void build() {

            view.rows.clear();
            view.actions.clear();
            view.entries.clear();
            view.inputs.clear();
            view.numbers.clear();
            if (view.section == WorkbenchSection.REGIONS) {
                regional.build();
            }
            else {
                editor.build();
            }

            view.pickerRows();
        }

        void configure() {

            build();
            view.entries.getFirst().run();
            build();
            action("Configure");
            build();
        }

        void action(String label) {

            Action action = view.actions.get(label);
            check(action != null && action.enabled, "Unavailable action: " + label);
            action.callback.run();
        }

        void row(String label) {

            check(view.rows.containsKey(label), "Missing row: " + label);
            view.rows.get(label).run();
        }
    }

    private record Action(boolean enabled, Runnable callback) {

    }

    private record NumberControl(DoubleConsumer change, Runnable reset, DoubleFunction<String> format) {

    }

    private static final class Input implements Supplier<String> {

        String text;
        final Consumer<String> change;

        Input(String text, Consumer<String> change) {

            this.text = text;
            this.change = change;
        }

        @Override
        public String get() {

            return text;
        }
    }

    private static final class View implements RecipeEditorView {

        private WorkbenchSection section = WorkbenchSection.DECORATIONS;

        final Map<String, Runnable> rows = new LinkedHashMap<>();
        final Map<String, Action> actions = new LinkedHashMap<>();
        final Map<String, Input> inputs = new LinkedHashMap<>();
        final Map<String, NumberControl> numbers = new LinkedHashMap<>();
        final List<Runnable> entries = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        Supplier<String> route;
        String rememberedRoute;

        Predicate<TreeBrushSettings.Variant> treeChoice;
        TreeBrushSettings.Variant selectedTree;
        Runnable treeCancel;

        @Override
        public void openTreeCatalogue(TreeBrushSettings.Variant selected, Predicate<TreeBrushSettings.Variant> choice,
                                      Runnable cancel) {

            selectedTree = selected;
            treeChoice = choice;
            treeCancel = cancel;
        }

        private record TreeChoice(View view, TreeType tree) implements Runnable {

            @Override
            public void run() {

                var value = TreeBrushSettings.Variant.defaults(tree);
                if (view.selectedTree != null && view.selectedTree.generator() == tree) {
                    value = view.selectedTree;
                }

                if (view.treeChoice.test(value)) {
                    view.treeChoice = null;
                }
            }
        }

        void pickerRows() {

            if (treeChoice == null) {
                return;
            }

            rows.put("< Tree settings", this::cancelPicker);
            for (TreeType tree : TreeType.values()) {
                rows.put(TreeNames.label(tree), new TreeChoice(this, tree));
            }
        }

        void cancelPicker() {

            treeCancel.run();
            treeChoice = null;
        }

        @Override
        public String selectedBiome() {

            return "forest";
        }

        @Override
        public void filter(String value, String hint, Consumer<String> change) {

            filterChange = change;
        }

        private Consumer<String> filterChange;

        @Override
        public void surfaceTargets(List<RegionVariant> variants, String current,
                                   boolean regional, Consumer<String> select) {

            targetChoice = select;
        }

        private Consumer<String> targetChoice;

        @Override
        public void recipeAction(String title, boolean enabled, Runnable action) {

            actions.put(title, new Action(enabled, action));
        }

        @Override
        public void selectableRow(String title, String tooltip, BooleanSupplier selected, Runnable action) {

            entries.add(action);
        }

        @Override
        public Supplier<String> textInput(String label, String value, int maxLength, String hint,
                                          Consumer<String> change) {

            Input input = new Input(value, change);
            inputs.put(label, input);
            return input;
        }

        @Override
        public void number(String label, double value, double min, double max, String help, DoubleConsumer change,
                           DoubleFunction<String> format, Runnable reset) {

            numbers.put(label, new NumberControl(change, reset, format));
        }

        @Override
        public void row(String title, Runnable action) {

            rows.put(title, action);
        }

        @Override
        public void note(String text) {

            notes.add(text);
        }

        @Override
        public void resetRecipeScroll() {

        }

        @Override
        public void heading(String text) {

        }

        @Override
        public void remember() {

            rememberedRoute = route.get();
        }

        @Override
        public void rebuildEditor() {

        }

        @Override
        public void select(WorkbenchSection section) {

            this.section = section;
        }

        @Override
        public void openTerrainPreview() {

        }

        @Override
        public void openPregeneration() {

        }

        @Override
        public void worldBiomeSelected(String id) {

        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
