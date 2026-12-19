package com.whichonespink.rtg.workbench.editor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;

import com.whichonespink.rtg.config.TerrainPreparation;
import com.whichonespink.rtg.generation.TerrainPreparationRuntime;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.surface.InitialSnow;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.water.CoastalCliffPalettes;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;
import com.whichonespink.rtg.surface.water.WaterSurfaces;
import com.whichonespink.rtg.terrain.SimplexTuning;
import com.whichonespink.rtg.workbench.editor.surface.SurfaceEditor;
import com.whichonespink.rtg.workbench.editor.surface.SurfaceEditorView;
import com.whichonespink.rtg.workbench.editor.terrain.TerrainEditor;
import com.whichonespink.rtg.workbench.editor.terrain.TerrainEditorView;
import com.whichonespink.rtg.workbench.editor.terrain.WorkbenchTerrainControls;

/**
 * Exercises world, terrain and surface editor callbacks through recording views.
 *
 * <p>The views capture controls and navigation requests so tests can invoke them without widgets.
 * Assertions check conversions, resets, successive draft updates and selected-biome scope while
 * ensuring the applied settings stay unchanged. Screen layout isn't tested here.</p>
 */
public final class WorkbenchEditorsTest {

    public static void run() throws IOException {

        layout();
        copySelection();
        var original = GenerationSettings.completePreset();
        check(WorkbenchChanges.between(original, original).isEmpty(), "Clean draft has no review entries");
        var changed = original.withCoast(original.coast().withCliffs(new GenerationSettings.CliffHeights(56, 60)));
        check(WorkbenchChanges.between(original, changed).contains(new WorkbenchChanges("", WorkbenchSection.TERRAIN)),
            "Review links to terrain");
        world();
        terrain();
        cliffPalettes();
        underground();
        profiles();
        surface();
        variantSurface();
        beachSurface();
    }

    private static void copySelection() {

        var view = new View();
        var names = List.of("Grass", "Podzol", "Moss");
        var selection = new CopySelection(view, names.size(), true);
        check(!selection.preview(names, 30, 32), "Appending too many mixes disables confirmation");
        view.rows.get("Select none").run();
        view.clear();
        check(!selection.preview(names, 30, 32), "Empty selection disables confirmation");
        view.rows.get("[ ] 3. Moss").run();
        view.rows.get("[ ] 1. Grass").run();
        view.clear();
        check(selection.preview(names, 30, 32), "Appending up to the limit is allowed");
        check(selection.collect(names).equals(List.of("Grass", "Moss")), "Selection preserves source order");
        view.rows.get("Mode: Append").run();
        view.rows.get("Select all").run();
        view.clear();
        check(!selection.append() && selection.preview(names, 32, 32), "Replacement ignores the old list size");
    }

    private static void layout() {

        for (int width : new int[]{320, 432, 559, 560, 854, 1280, 1920}) {
            var stretched = WorkbenchLayout.measure(width, true, 10000, 10000);
            check(stretched.navigation() >= 105 && stretched.editor() >= 168,
                "Saved widths keep navigation and the editor visible after GUI scale changes");

            for (boolean decorations : new boolean[]{false, true}) {
                var layout = WorkbenchLayout.measure(width, decorations);
                int used = layout.navigation() + 30 + layout.editor();
                if (layout.actions() > 0) {
                    used += layout.actions() + 20;
                }

                if (used != width || layout.editor() < 160 || (!decorations && layout.actions() > 0)) {
                    throw new AssertionError("Invalid Workbench panel widths at " + width);
                }

                if (layout.biomeWidth() + 140 > width) {
                    throw new AssertionError("Biome selector overlaps the title at " + width);
                }
            }
        }
    }

    private static WorkbenchEditingSession session() {

        WorkbenchEditingSession session = new WorkbenchEditingSession();
        session.load(new WorkbenchEditingSession.Source() {
            @Override
            public long seed() {

                return 42;
            }

            @Override
            public GenerationSettings draft(long seed) {

                return GenerationSettings.completePreset();
            }

            @Override
            public GenerationSettings applied() {

                // Setting this the same for now
                return GenerationSettings.completePreset();
            }
        });
        return session;
    }

    private static void selectPreparation(View view, WorldEditor editor, Path path, String current,
                                          String option, TerrainPreparation expected) {

        view.clear();
        editor.build();
        view.rows.get("Terrain preparation: " + current).run();
        view.clear();
        editor.build();
        view.rows.get(option).run();
        check(TerrainPreparation.load(path).settings() == expected, "Saved " + expected.label());
        check(TerrainPreparationRuntime.active() == TerrainPreparation.AGGRESSIVE, "Active mode remains unchanged");
    }

    private static void world() throws IOException {

        WorkbenchEditingSession session = session();
        View view = new View();
        Path config = Path.of("build", "world-editor-test", "performance.json5").toAbsolutePath();
        Files.createDirectories(config.getParent());
        Files.writeString(config, "{}");
        WorldEditor editor = new WorldEditor(session, view, config);
        var initial = session.draft();
        var active = TerrainPreparationRuntime.active();
        selectPreparation(view, editor, config, "Aggressive", "Standard - original behaviour",
            TerrainPreparation.STANDARD);
        selectPreparation(view, editor, config, "Standard", "Optimised - release after carving",
            TerrainPreparation.OPTIMISED);
        selectPreparation(view, editor, config, "Optimised", "Aggressive - also delay preparation",
            TerrainPreparation.AGGRESSIVE);
        check(initial.equals(session.draft()), "Performance controls leave world settings unchanged");
        check(active == TerrainPreparationRuntime.active(), "Saved mode waits for the next world load");
        view.clear();
        editor.build();
        check(view.numbers.size() == 6, "World control count");
        GenerationSettings before = session.draft();
        view.numbers.get("Climate / region breadth").change.accept(2.75);
        check(session.draft().equals(before.withWorld(before.world().withClimateBreadth(2.75))), "Climate edit");
        before = session.draft();
        view.numbers.get("continentality spread").change.accept(10);
        check(session.draft().equals(before.withWorld(before.world().withContinentalBreadth(2))), "Spread conversion");
        before = session.draft();
        view.numbers.get("Landward adjustment").change.accept(3);
        check(session.draft().equals(before.withWorld(before.world().withLandBias(3 * .03))), "Bias conversion");
        before = session.draft();
        view.numbers.get("Ocean basin depth change").change.accept(15);
        check(session.draft().equals(before.withOceanDepthAdjustment(15)), "Basin edit");
        before = session.draft();
        view.numbers.get("Ocean shelf depth change").change.accept(8);
        check(session.draft().equals(before.withShelfDepthAdjustment(8)), "Shelf edit");
        before = session.draft();
        view.numbers.get("River corridor spread").change.accept(-4);
        check(session.draft().equals(before.withWorld(before.world().withRiverSpread(-4))), "River edit");
        before = session.draft();
        view.rows.get("Load river spacing pass").run();
        check(session.draft().equals(before.withWorld(WorkbenchTerrainControls.riverSpacingPreset(before.world()))),
            "Preset reads the latest draft");
        view.rows.get("Single-biome RTG world").run();
        check(editor.pickingBiome(), "Picker opens");
        view.clear();
        editor.build();
        view.rows.get("Forest").run();
        check(!editor.pickingBiome() && view.biome.equals("forest") && session.draft().world().singleBiome()
                && session.draft().world().biome().equals("forest"),
            "Selecting a biome updates settings and closes picker");
        check(view.rebuilds > 0, "Editor requests screen rebuilds");
        check(session.applied().equals(GenerationSettings.completePreset()),
            "World edits leave applied settings unchanged");
    }

    private static void terrain() {

        WorkbenchEditingSession session = session();
        View view = new View();
        TerrainEditor editor = new TerrainEditor(session, view);
        editor.build();
        var controlDefs = WorkbenchTerrainControls.forSettings(session.draft());
        check(view.numbers.size() == controlDefs.length + 2, "Terrain controls and both cliff heights");
        check(view.numbers.containsKey("Minimum cliff height") && view.numbers.containsKey("Maximum cliff height"),
            "Both cliff height controls are present");

        var applied = session.applied();
        for (var controlDef : controlDefs) {
            NumberControl control = view.numbers.get(controlDef.label);
            check(control != null && control.min == controlDef.minimum()
                && control.max == controlDef.maximum(), "Terrain slider bounds for " + controlDef.label);
            GenerationSettings before = session.draft();
            control.change.accept(control.max);
            check(session.dirty() && session.applied() == applied, "Only the draft changes for " + controlDef.label);
            check(session.draft().equals(controlDef.edit(before, control.max)),
                "Terrain callback for " + controlDef.label);
            before = session.draft();
            control.reset.run();
            check(session.draft().equals(controlDef.edit(before,
                controlDef.value(GenerationSettings.completePreset()))), "Terrain reset");
        }

        var before = session.draft();
        var minimum = view.numbers.get("Minimum cliff height");
        var maximum = view.numbers.get("Maximum cliff height");
        check(minimum.min == 0 && maximum.max == 64, "Cliff authoring bounds");
        minimum.change.accept(56);
        var expected = before.withCoast(before.coast().withCliffs(new GenerationSettings.CliffHeights(56, 56)));
        check(session.draft().equals(expected), "Minimum raises maximum without changing other settings");
        maximum.change.accept(60);
        check(session.draft().coast().cliffs().equals(new GenerationSettings.CliffHeights(56, 60)),
            "Maximum edits preserve minimum");
        maximum.change.accept(5);
        check(session.draft().coast().cliffs().equals(new GenerationSettings.CliffHeights(5, 5)),
            "Maximum lowers minimum to keep a valid range");
        minimum.reset.run();
        maximum.reset.run();
        check(session.draft().equals(
                before.withCoast(before.coast().withCliffs(GenerationSettings.CliffHeights.defaults()))),
            "Cliff reset preserves unrelated authoring settings");

        check(!view.rows.containsKey("Cliff palettes"), "Terrain leaves palettes to surface defaults");
        var beforeSurfaceToggle = session.draft();
        var surfaceView = new View();
        var surfaceEditor = new SurfaceEditor(session, surfaceView);
        surfaceEditor.buildDefaults();
        surfaceView.rows.get("Cliff surfaces: Styled cliffs").run();
        var bounds = beforeSurfaceToggle.coast().cliffs();
        var biomeBounds = new GenerationSettings.CliffHeights(bounds.minimum(), bounds.maximum(),
            GenerationSettings.CliffSurface.BIOME);
        check(
            session.draft().equals(beforeSurfaceToggle.withCoast(beforeSurfaceToggle.coast().withCliffs(biomeBounds))),
            "Surface comparison preserves terrain and all other authoring settings");
        view.numbers.get("Minimum cliff height").change.accept(10);
        check(session.draft().coast().cliffs().surfaces() == GenerationSettings.CliffSurface.BIOME,
            "Height edits preserve surface comparison mode");

        view.rows.get("Open 3D terrain preview").run();
        check(view.previews == 1, "Preview navigation goes through screen");
        view.rows.get("OpenSimplex2S profile settings").run();
        check(view.section == WorkbenchSection.SIMPLEX, "Section navigation goes through screen");
    }

    private static void underground() {

        var session = session();
        var original = session.draft();
        var view = new View();
        var editor = new TerrainEditor(session, view);
        editor.build();
        view.rows.get("Underground rivers").run();
        view.clear();
        editor.build();
        view.rows.get("Enabled: true").run();
        view.numbers.get("Glowberry abundance").change.accept(20);
        view.numbers.get("Minimum vine length").change.accept(10);
        var settings = session.draft().world().undergroundRivers();
        check(!settings.enabled() && settings.vineAbundance() == .2
                && settings.minimumVineLength() == 10 && settings.maximumVineLength() == 10,
            "Underground callbacks retain settings and valid length bounds");
        view.rows.get("Base rock: minecraft:stone").run();
        view.clear();
        editor.build();
        view.searchChange.accept("minecraft:gold_block");
        view.clear();
        editor.build();
        for (var row : view.rows.entrySet()) {
            if (row.getKey().endsWith(" / minecraft:gold_block")) {
                row.getValue().run();
                break;
            }
        }

        check(session.draft().world().undergroundRivers().palette().get(0).equals("minecraft:gold_block"),
            "Underground picker uses registered blocks");
        check(session.draft().equals(original.withWorld(original.world().withUndergroundRivers(
            session.draft().world().undergroundRivers()))), "Unrelated authoring settings stay intact");
        editor.resetNavigation();
        view.clear();
        editor.build();
        check(view.rows.containsKey("Underground rivers"), "Navigation reset returns to terrain");
    }

    private static void cliffPalettes() {

        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var session = session();
        var before = session.draft();
        var view = new View();
        var editor = new SurfaceEditor(session, view);
        editor.buildDefaults();
        view.rows.get("Cliff palettes").run();
        view.clear();
        editor.buildDefaults();
        check(view.rows.keySet().containsAll(List.of("Pale", "Dark", "Warm", "Frozen")), "Four palette editors");
        view.rows.get("Warm").run();
        view.clear();
        editor.buildDefaults();
        view.numbers.get("Layer 1 thickness").change.accept(7);
        var warm = before.coast().palettes().warm().with(0,
            new CoastalCliffPalettes.Layer("minecraft:brown_concrete_powder", 7));
        var expected = before.withCoast(before.coast().withPalettes(before.coast().palettes()
            .with(CoastalCliffStyle.Family.WARM, warm)));
        check(session.draft().equals(expected), "Thickness changes only the selected palette layer");
        view.rows.get("Layer 1: minecraft:brown_concrete_powder").run();
        view.clear();
        editor.buildDefaults();
        view.searchChange.accept("minecraft:gold_block");
        view.clear();
        editor.buildDefaults();
        int choices = 0;
        Runnable choose = null;
        for (var row : view.rows.entrySet()) {
            if (row.getKey().contains(" / minecraft:")) {
                choices++;
                choose = row.getValue();
            }
        }

        check(choices == 1, "Namespaced block search filters all registered blocks");
        choose.run();
        warm = warm.with(0, new CoastalCliffPalettes.Layer("minecraft:gold_block", 7));
        expected = before.withCoast(before.coast().withPalettes(before.coast().palettes()
            .with(CoastalCliffStyle.Family.WARM, warm)));
        check(session.draft().equals(expected), "Block picker preserves thickness and unrelated settings");
        view.clear();
        editor.buildDefaults();
        view.rows.get("Layer 1: minecraft:gold_block").run();
        view.clear();
        editor.buildDefaults();
        check(view.searchText.isEmpty(), "Reopening picker clears the previous search");
        view.searchChange.accept("packed mud");
        view.clear();
        editor.buildDefaults();
        boolean foundPackedMud = false;
        for (String title : view.rows.keySet()) {
            if (title.endsWith(" / minecraft:packed_mud")) {
                foundPackedMud = true;
            }
        }

        check(foundPackedMud, "Block display names are searchable");
        view.rows.get("< Palette").run();
        check(session.draft().equals(expected), "Backing out of search doesn't edit settings");
        view.clear();
        editor.buildDefaults();
        view.rows.get("Reset palette").run();
        check(session.draft().equals(before), "Reset restores just the edited style");
        editor.resetNavigation();
        view.clear();
        editor.buildDefaults();
        check(view.rows.containsKey("Cliff palettes") && !view.rows.containsKey("Reset palette"),
            "Section navigation returns to surface defaults, not a stale picker");
    }

    private static void profiles() {

        for (SimplexTuning.Family family : SimplexTuning.Family.values()) {
            WorkbenchEditingSession session = session();
            View view = new View();
            TerrainEditor editor = new TerrainEditor(session, view);
            editor.buildSimplex();
            String title = family.label + " ["
                + (session.draft().simplex().shape(family).strength() > 0 ? "ON" : "baseline") + "]";
            view.rows.get(title).run();
            check(editor.selectedFamily() == family && view.remembers == 1, "Profile selection remembers route");
            view.clear();
            editor.buildSimplex();
            check(view.numbers.size() == 4, "Profile controls");
            String[] names = {"Blend", "Scale", "Relief", "Octaves"};
            for (int i = 0; i < names.length; i++) {
                NumberControl control = view.numbers.get(names[i]);
                GenerationSettings before = session.draft();
                control.change.accept(control.max);
                check(session.draft().equals(before.withSimplex(before.simplex().with(family,
                    before.simplex().shape(family).with(i, control.max)))), "Profile edits preserve other settings");
                before = session.draft();
                control.reset.run();
                check(session.draft().equals(before.withSimplex(before.simplex().with(family,
                    before.simplex().shape(family).with(i, family.recommended().value(i))))), "Profile reset");
            }

            view.rows.get("< All terrain profiles").run();
            check(editor.selectedFamily() == null && view.remembers == 2, "Return remembers the profile route");
        }
    }

    private static void beachSurface() {

        var session = session();
        var view = new View();
        view.biome = "beach";
        view.section = WorkbenchSection.SURFACE;
        String biome = "minecraft:beach";
        var original = session.draft();
        var selected = session.selectedVariant(biome);
        var editor = new SurfaceEditor(session, view);
        click(view, editor, selected.name());
        var base = Treatment.from(original.surface().ground(), biome);
        for (int i = 0; i < 2; i++) {
            view.clear();
            editor.buildBiome();
            if (view.rows.containsKey("Mode: Replace (cycle)")) {
                break;
            }

            if (view.rows.containsKey("Mode: Inherit (cycle)")) {
                click(view, editor, "Mode: Inherit (cycle)");
            }
            else {
                click(view, editor, "Mode: Extend (cycle)");
            }
        }

        view.clear();
        editor.buildBiome();
        view.numbers.get("Underwater reach").change.accept(3);
        click(view, editor, "Override strata");
        click(view, editor, "Inherit strata");
        click(view, editor, "Override all mixes");
        click(view, editor, "Inherit surface mixes");
        var result = session.draft();
        var book = result.surface().ground();
        var saved = book.variants(biome).get(selected.id());
        check(saved.resolve(base).features().treatment().shallows().reach() == 3
            && !saved.settings().get("features.strata").active()
            && !saved.settings().get("mixes").active(), "Beach keeps dormant collections and independent reach");
        check(base.equals(Treatment.from(book, biome)) && result.decorations().equals(original.decorations())
            && result.regions().equals(original.regions()), "Beach surface edits leave other definitions alone");
    }

    private static void variantSurface() {

        var session = session();
        var view = new View();
        view.biome = "forest";
        view.section = WorkbenchSection.SURFACE;
        String biome = "minecraft:forest";
        var selected = session.selectedVariant(biome);
        String id = selected.id();
        var editor = new SurfaceEditor(session, view);
        var beforeVariantEdit = session.draft();
        var base = Treatment.from(session.draft().surface().ground(), biome);
        click(view, editor, selected.name());
        click(view, editor, "Mode: Inherit (cycle)");
        click(view, editor, "Inherit Terrestrial mode");
        click(view, editor, "Restore Terrestrial mode");
        click(view, editor, "Override all mixes");
        click(view, editor, "Add surface mix");
        editor.resetNavigation();
        click(view, editor, "Inherit surface mixes");
        check(!view.rows.containsKey("Stepped snow: OFF"), "Variant excludes biome-wide controls");
        click(view, editor, "Inherit entire surface");
        check(!view.rows.containsKey("Add surface mix"), "Inherited mixes are read-only");
        var saved = session.draft().surface().ground().variants(biome).get(id);
        check(saved.paused() && saved.resolve(base).equals(base) && saved.settings().size() == 2,
            "Master switch suspends selected overrides without capturing other settings");
        click(view, editor, "Biome base");
        click(view, editor, "Placement: Vanilla (cycle)");
        click(view, editor, selected.name());
        click(view, editor, "Customise surface");
        click(view, editor, "Restore surface mixes");
        var book = session.draft().surface().ground();
        var changed = Treatment.from(book, biome);
        var own = book.variants(biome).get(id).resolve(changed);
        check(changed.mixes().equals(base.mixes()) && own.mixes().size() == base.mixes().size() + 1
                && own.initialSnow().mode() == InitialSnow.Mode.DISABLED,
            "Restored collection stays independent while inherited values follow base edits");
        var review = WorkbenchChanges.between(beforeVariantEdit, session.draft());
        check(review.size() == 2 && review.contains(new WorkbenchChanges("forest", WorkbenchSection.SURFACE))
                && review.contains(new WorkbenchChanges("forest", WorkbenchSection.SURFACE, id)),
            "Review links separately to the biome base and its variant");
        var snapshot = session.draft();
        click(view, editor, "Biome base");
        click(view, editor, "Copy surface or section...");
        click(view, editor, "Whole terrestrial surface");
        click(view, editor, biome + " / " + selected.name());
        click(view, editor, "< Cancel");
        check(session.draft().equals(snapshot), "Variant copy can be cancelled");
        click(view, editor, "Copy surface or section...");
        click(view, editor, "Whole terrestrial surface");
        click(view, editor, biome + " / " + selected.name());
        click(view, editor, "Confirm replacement");
        var copied = Treatment.from(session.draft().surface().ground(), biome);
        check(copied.mixes().size() == own.mixes().size()
                && !copied.mixes().getLast().id().equals(own.mixes().getLast().id())
                && copied.initialSnow().equals(changed.initialSnow()),
            "Custom copy uses fresh mixes and keeps unrelated fields");
        session.edit(snapshot);
        click(view, editor, selected.name());
        click(view, editor, "Manage overrides");
        click(view, editor, "Own / Terrestrial mode / EXTEND");
        click(view, editor, "Inherit from base");
        click(view, editor, "Restore override");
        click(view, editor, "Clear override");
        click(view, editor, "Cancel");
        click(view, editor, "< All settings");
        click(view, editor, "Reset all from base");
        click(view, editor, "Confirm reset");
        var reset = session.draft().surface().ground().variants(biome).get(id);
        check(reset.settings().size() == 2 && reset.resolve(changed).equals(changed),
            "Reset keeps the selected overrides");
        click(view, editor, "Clear all overrides");
        click(view, editor, "Confirm clear");
        check(session.draft().surface().ground().variants(biome).isEmpty(), "Clear removes stored settings");
    }

    private static void surface() {

        var picker = new View();
        for (String name : List.of("ice", "gravel", "stone_slab", "powder_snow", "chest", "air", "water")) {
            picker.material(Identifier.parse("minecraft:" + name), picker::clear);
        }

        check(picker.rows.size() == 4 && picker.warnings == 4 && picker.restricted == 3,
            "Surface pickers distinguish warnings and restrictions");

        WorkbenchEditingSession session = session();
        View view = new View();
        view.biome = "forest";
        view.section = WorkbenchSection.SURFACE;
        SurfaceEditor editor = new SurfaceEditor(session, view);
        GenerationSettings original = session.draft();
        String key = "minecraft:forest";
        editor.buildBiome();
        check(view.rows.containsKey("Mode: Inherit (cycle)") && !view.rows.containsKey("Add surface mix")
            && !view.numbers.containsKey("Filler depth"), "Unconfigured biomes inherit without ground overrides");
        click(view, editor, "Mode: Inherit (cycle)");
        click(view, editor, "Add surface mix");
        view.clear();
        editor.buildBiome();
        view.numbers.get("Broad scale").change.accept(33);
        view.numbers.get("Detail scale").change.accept(7);
        check(session.draft().surface().ground().rules(key).getFirst().scale() == 33
                && session.draft().surface().ground().rules(key).getFirst().detailScale() == 7,
            "Rule sliders compose against the latest draft");
        editor.resetNavigation();
        view.clear();
        editor.buildBiome();
        view.rows.get("Add surface mix").run();
        view.clear();
        editor.buildBiome();
        view.rows.get("Move rule up").run();
        check(session.draft().surface().ground().rules(key).get(1).scale() == 33, "Rule order changes exactly");
        view.clear();
        editor.buildBiome();
        view.rows.get("Remove rule").run();
        check(session.draft().surface().ground().rules(key).size() == 1
                && session.draft().surface().ground().rules(key).getFirst().scale() == 33,
            "Moving a rule keeps that rule selected for removal");

        editor.resetNavigation();
        view.clear();
        editor.buildBiome();
        view.rows.get("Customise river beds").run();
        view.clear();
        editor.buildBiome();
        view.numbers.get("Patch size").change.accept(37);
        view.numbers.get("Coverage").change.accept(.73);
        WaterSurfaces water = session.draft().surface().ground().water();
        check(water.bed(key).value(0) == 37 && water.bed(key).value(1) == .73,
            "Water edits compose against the latest treatment");
        editor.resetNavigation();
        view.section = WorkbenchSection.MOUNTAINS;
        view.clear();
        editor.buildDefaults();
        view.rows.get("Restore water defaults").run();
        WaterSurfaces reset = session.draft().surface().ground().water();
        check(reset.beds().equals(WaterSurfaces.Treatment.bed())
            && reset.banks().equals(WaterSurfaces.Treatment.bank())
            && reset.bedOverrides().equals(water.bedOverrides()) && reset.overrides().equals(water.overrides())
            && reset.policies().equals(water.policies()), "Global water reset preserves overrides and policies");
        view.section = WorkbenchSection.SURFACE;
        editor.resetNavigation();
        view.clear();
        editor.buildBiome();
        view.rows.get("Inherit global river beds").run();
        check(!session.draft().surface().ground().water().bedOverrides().containsKey(key),
            "Water inheritance removes only the treatment override");
        check(editor.pickerRoute().equals("0/0/-1")
                && editor.ruleRoute().equals(new SurfaceEditor(session, view).ruleRoute()),
            "Navigation reset preserves route encoding");
        view.clear();
        editor.buildBiome();
        var surface = session.draft().surface();
        var beforeCopy = surface.ground().initialSnow("minecraft:grove",
            new InitialSnow(InitialSnow.Mode.SNOW_BLOCKS_ONLY, Set.of()));
        session.edit(session.draft().withSurface(surface.ground(beforeCopy)));
        click(view, editor, "Copy surface or section...");
        click(view, editor, "Initial snowfall");
        click(view, editor, "minecraft:grove");
        click(view, editor, "Confirm replacement");
        var grove = beforeCopy.initialSnow("minecraft:grove");
        check(session.draft().surface().ground().equals(beforeCopy.initialSnow(key, grove)),
            "Copy initial snowfall without changing the rest of the surface");
        click(view, editor, "Placement: Snow blocks only (cycle)");
        click(view, editor, "Placement: Allowed blocks (cycle)");
        click(view, editor, "Placement: Excluded blocks (cycle)");
        click(view, editor, "Placement: Vanilla (cycle)");
        click(view, editor, "Placement: Disabled (cycle)");
        click(view, editor, "Placement: Snow blocks only (cycle)");
        click(view, editor, "Select ground blocks (0)");
        view.clear();
        editor.buildBiome();
        String stoneRow = "";
        for (String row : view.rows.keySet()) {
            if (row.endsWith(" / minecraft:stone")) {
                stoneRow = row;
                break;
            }
        }

        check(!stoneRow.isEmpty(), "Snow picker offers registered blocks");
        view.rows.get(stoneRow).run();
        click(view, editor, "< Done");
        click(view, editor, "Placement: Allowed blocks (cycle)");
        check(session.draft().surface().ground().initialSnow(key).blocks().contains("minecraft:stone"),
            "Snow filters preserve the selection when switching modes");
        check(session.draft().surface().ground().initialSnow("minecraft:grove").equals(grove),
            "Editing a copy leaves the source untouched");
        click(view, editor, "Remove minecraft:stone");
        click(view, editor, "Placement: Excluded blocks (cycle)");
        view.clear();
        editor.buildBiome();
        check(!view.rows.containsKey("Select ground blocks (0)"), "Vanilla hides the ground picker");
        String snowLabel = session.draft().surface().ground().steppedSnow(
            key) ? "Stepped snow: ON" : "Stepped snow: OFF";
        boolean oldSnow = session.draft().surface().ground().steppedSnow(key);
        view.rows.get(snowLabel).run();
        check(session.draft().surface().ground().steppedSnow(key) != oldSnow, "Snow toggle edits selected biome");
        view.rows.get("Customise river banks").run();
        view.clear();
        editor.buildBiome();
        view.rows.get("Load lush bank preset").run();
        check(session.draft().surface().ground().water().bank(key).equals(WaterSurfaces.Treatment.lushBank()),
            "Bank preset updates only the selected treatment");
        view.clear();
        editor.buildBiome();
        view.rows.get("Restore treatment defaults").run();
        check(session.draft().surface().ground().water().overrides().containsKey(key)
                && session.draft().surface().ground().water().bank(key).equals(WaterSurfaces.Treatment.bank()),
            "Treatment reset retains an explicit override");
        editor.resetNavigation();
        view.clear();
        view.preserved = true;
        view.notes.clear();
        editor.buildBiome();
        check(view.notes.contains("Water banks effective: Preserve (biome tag)"),
            "Automatic policy respects live tags");
        WaterSurfaces beforePolicy = session.draft().surface().ground().water();
        view.rows.get("Water banks: " + beforePolicy.mode(key, false).label()).run();
        check(session.draft().surface().ground().water().mode(key, false) == beforePolicy.mode(key, false).next(),
            "Policy cycles without changing treatments");
        check(session.draft().surface().ground().water().overrides().equals(beforePolicy.overrides()),
            "Policy edit preserves bank palettes");
        view.clear();
        editor.buildBiome();
        view.rows.get("Inherit global river banks").run();
        check(!session.draft().surface().ground().water().overrides().containsKey(key)
                && session.draft().surface().ground().water().policies().containsKey(key),
            "Inheriting bank materials preserves the separate policy");

        view.biome = "badlands";
        editor.resetNavigation();
        view.clear();
        editor.buildBiome();
        click(view, editor, "Mode: Inherit (cycle)");
        click(view, editor, "Mode: Extend (cycle)");
        view.clear();
        editor.buildBiome();
        if (view.rows.containsKey("Slope cover: OFF")) {
            view.rows.get("Slope cover: OFF").run();
            view.clear();
            editor.buildBiome();
        }

        var strata = session.draft().surface().ground().features("minecraft:badlands").strata();
        view.numbers.get("Top / filler slope threshold (degrees)").change.accept(1.2);
        check(session.draft().surface().ground().features("minecraft:badlands").cover().threshold() == 1.2,
            "Biome slope threshold edit");
        view.numbers.get("Top / filler slope threshold (degrees)").reset.run();
        check(session.draft().surface().ground().features("minecraft:badlands").cover().threshold() == Math.toDegrees(
                Math.atan(.5)),
            "Biome slope threshold reset");
        check(session.draft().surface().ground().features("minecraft:badlands").strata().equals(strata),
            "Slope cover edits preserve independent strata settings");
        view.biome = "forest";
        click(view, editor, "Mode: Extend (cycle)");
        session.edit(session.draft().withSurface(session.draft().surface().ground(
            session.draft().surface().ground().base(key,
                new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 5)))));
        view.clear();
        editor.buildBiome();
        view.numbers.get("Filler depth").change.accept(7);
        check(session.draft().surface().ground().base(key).depth() == 7, "Base filler depth edits selected biome");
        view.rows.get("Inherit entire base surface").run();
        check(session.draft().surface().ground().base(key).equals(SurfaceBook.Base.inherit()),
            "Base inheritance restores the entire base surface");
        view.clear();
        editor.buildBiome();
        check(!view.rows.containsKey("Include filler: OFF"), "Zero reach hides wet options");
        view.numbers.get("Underwater reach").change.accept(4);
        click(view, editor, "Include surface mixes: OFF");
        click(view, editor, "Include filler: OFF");
        click(view, editor, "Inland bed priority: Water treatment");
        var wet = session.draft().surface().ground().features(key).treatment().shallows();
        check(wet.reach() == 4 && wet.mixes() && wet.filler() && wet.terrestrialFirst(), "Underwater controls");
        click(view, editor, "Rock shading: OFF");
        click(view, editor, "Add rock mix");
        click(view, editor, "Duplicate mix");
        var rocks = session.draft().surface().ground().features(key).treatment().rock().mixes();
        check(rocks.size() == 2 && !rocks.get(0).id().equals(rocks.get(1).id()), "Independent rock mix copies");
        click(view, editor, "Move rule up");
        check(session.draft().surface().ground().features(key).treatment().rock().mixes().getFirst().equals(
                rocks.getLast()),
            "Rock ordering retains identity");
        click(view, editor, "< Surface");
        click(view, editor, "Snow cover: OFF");
        view.clear();
        editor.buildBiome();
        check(!view.numbers.containsKey("Slope variation scale"), "Inactive slope variation hides its scale");
        view.numbers.get("Slope variation (degrees)").change.accept(6);
        view.numbers.get("Coverage (%)").change.accept(95);
        view.clear();
        editor.buildBiome();
        check(view.numbers.containsKey("Slope variation scale") && view.numbers.containsKey("Patch scale"),
            "Active snow variation exposes both scales");
        var forest = session.draft().surface().ground().features(key);
        check(forest.treatment().snow().coverage() == .95 && forest.treatment().snow().variation() == 6,
            "Sliders preserve adjacent edits");
        view.biome = "plains";
        editor.resetNavigation();
        var before = session.draft();
        click(view, editor, "Copy surface or section...");
        click(view, editor, "Whole terrestrial surface");
        click(view, editor, key);
        click(view, editor, "< Cancel");
        check(session.draft().equals(before), "Cancelling a copy leaves the destination intact");
        click(view, editor, "Copy surface or section...");
        click(view, editor, "Whole terrestrial surface");
        click(view, editor, key);
        click(view, editor, "Confirm replacement");
        var copied = session.draft().surface().ground().features("minecraft:plains").treatment();
        check(copied.shallows().equals(wet) && copied.snow().equals(forest.treatment().snow())
            && !copied.rock().mixes().getFirst().id().equals(rocks.getLast().id()), "Independent terrestrial copy");
        click(view, editor, "Mode: Replace (cycle)");
        click(view, editor, "Mode: Inherit (cycle)");
        click(view, editor, "Add surface mix");
        var added = session.draft().surface().ground().rules("minecraft:plains").getLast();
        check(added.ground().isEmpty() && added.target().name().equals("SELECTED"), "Extend starts narrowly");
        check(session.applied().equals(GenerationSettings.completePreset()),
            "Surface edits leave applied settings unchanged");
        check(session.draft().withSurface(original.surface()).equals(original),
            "Surface edits preserve terrain, colours, recipes and world authoring settings");
    }

    private static void click(View view, SurfaceEditor editor, String label) {

        view.clear();
        editor.buildBiome();
        check(view.rows.containsKey(label), "Missing surface control " + label);
        view.rows.get(label).run();
    }

    private record NumberControl(double min, double max, DoubleConsumer change, Runnable reset) {

    }

    private static final class View implements SurfaceEditorView, TerrainEditorView {

        final Map<String, Runnable> rows = new LinkedHashMap<>();
        final Map<String, NumberControl> numbers = new LinkedHashMap<>();
        int remembers, rebuilds, previews;
        int warnings, restricted;
        String biome;
        String searchText;
        Consumer<String> searchChange;
        Boolean preserved;
        final List<String> notes = new ArrayList<>();
        WorkbenchSection section;

        void clear() {

            rows.clear();
            numbers.clear();
        }

        @Override
        public void materialRow(String title, boolean enabled, String tooltip, Runnable action) {

            if (enabled) {
                row(title, action);
                if (!tooltip.isEmpty()) {
                    warnings++;
                }
            }
            else if (!tooltip.isEmpty()) {
                restricted++;
            }
        }

        @Override
        public String selectedBiome() {

            return biome;
        }

        @Override
        public WorkbenchSection section() {

            return section;
        }

        @Override
        public void search(String value, String hint, Consumer<String> change) {

            searchText = value;
            searchChange = change;
        }

        @Override
        public Boolean waterPreserved(String key, boolean bed) {

            return preserved;
        }

        @Override
        public void heading(String text) {

        }

        @Override
        public void note(String text) {

            notes.add(text);
        }

        private record TargetAction(Consumer<String> select, String id) implements Runnable {

            @Override
            public void run() {

                select.accept(id);
            }
        }

        @Override
        public void surfaceTargets(List<RegionVariant> variants, String current, boolean regional,
                                   Consumer<String> select) {

            rows.put("Biome base", new TargetAction(select, ""));
            for (var variant : variants) {
                rows.put(variant.name(), new TargetAction(select, variant.id()));
            }
        }

        @Override
        public void row(String title, Runnable action) {

            rows.put(title, action);
        }

        @Override
        public void number(String label, double value, double min, double max, String help, DoubleConsumer change,
                           DoubleFunction<String> format, Runnable reset) {

            numbers.put(label, new NumberControl(min, max, change, reset));
        }

        @Override
        public void remember() {

            remembers++;
        }

        @Override
        public void rebuildEditor() {

            rebuilds++;
        }

        @Override
        public void select(WorkbenchSection section) {

            this.section = section;
        }

        @Override
        public void openTerrainPreview() {

            previews++;
        }

        @Override
        public void openPregeneration() {

        }

        @Override
        public void worldBiomeSelected(String id) {

            biome = id;
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
