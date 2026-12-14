package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfacePalette.Entry;
import com.whichonespink.rtg.surface.SurfacePalette;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrainConditions;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;
import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;
import com.whichonespink.rtg.surface.water.WaterSurfaces;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchScreen;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Builds global and biome-specific surface controls, including rock and water treatments.
 *
 * <p>The shared session holds the draft. This editor updates base materials, ordered surface rules
 * and scoped treatments while SurfaceEditorView supplies widgets and live biome information.</p>
 *
 * <p>Rule selection, block searches and water-treatment navigation stay here across widget
 * rebuilds. They aren't surface settings and don't take part in painting terrain.</p>
 */
public final class SurfaceEditor {

    private final WorkbenchEditingSession session;
    private final SurfaceEditorView view;
    private final BiomeSurfaceEditor biomeSurfaces;
    private final RegionalPaletteEditor regionalPalettes;
    private boolean regionalEditor;
    private final CliffPaletteEditor cliffPalettes;
    private boolean editingCliffs;
    private int waterEditor = 0, waterMaterial = -1;
    private String waterSearch = "";
    private boolean waterAllBlocks;
    private boolean copyShading;
    private String shadingSource;
    private int rockMaterial = -1;
    private String rockSearch = "";
    private int basePicker;
    private String baseSearch = "";
    private final MixTerrainEditor terrainEditor;
    private final TerrestrialEditor terrestrial;
    private static final int PRIMARY = -1;
    private static final int ADD_MATERIAL = -2;
    private int paletteIndex = PRIMARY;
    private boolean rockMix;
    private boolean copyMix;
    private int surfaceRule = -1;
    private boolean rockEditor, surfaceMaterials, surfaceGroundPicker;
    private String surfaceSearch = "";

    public SurfaceEditor(WorkbenchEditingSession session, SurfaceEditorView view) {

        this.session = session;
        this.view = view;
        terrainEditor = new MixTerrainEditor(view, this::currentTerrain, this::saveTerrain);
        terrestrial = new TerrestrialEditor(session, view, this::currentRule, this::replaceMix);
        biomeSurfaces = new BiomeSurfaceEditor(session, view);
        cliffPalettes = new CliffPaletteEditor(session, view);
        regionalPalettes = new RegionalPaletteEditor(view, this::closeRegionalPalettes);
    }

    public boolean backFromShadingCopy() {

        if (!copyShading) {
            return false;
        }

        if (shadingSource != null) {
            shadingSource = null;
        }
        else {
            copyShading = false;
        }

        view.rebuildEditor();
        return true;
    }

    public void resetNavigation() {

        terrainEditor.reset();
        paletteIndex = PRIMARY;
        copyMix = false;
        biomeSurfaces.reset();
        terrestrial.reset();
        rockMix = false;
        editingCliffs = false;
        cliffPalettes.resetNavigation();
        regionalEditor = false;
        regionalPalettes.reset();
        surfaceRule = -1;
        basePicker = 0;
        waterEditor = 0;
        waterMaterial = -1;
        rockEditor = false;
        copyShading = false;
        shadingSource = null;
        rockMaterial = -1;
        surfaceMaterials = false;
        surfaceGroundPicker = false;
    }

    public String pickerRoute() {

        return copyShading + "/" + shadingSource + "/" + rockMaterial + "/" + basePicker + "/" + waterEditor + "/" + waterMaterial;
    }

    public String ruleRoute() {

        return terrestrial.route() + "/" + rockMix + "/" + surfaceRule + "/" + copyMix + "/" + rockEditor + "/" + surfaceMaterials + "/" + surfaceGroundPicker + "/" + paletteIndex
            + "/" + regionalEditor + "/" + regionalPalettes.route()
            + "/" + editingCliffs + "/" + cliffPalettes.route() + "/" + biomeSurfaces.route();
    }

    public void buildDefaults() {

        if (editingCliffs) {
            view.row("< Surface defaults", this::closeCliffs);
            cliffPalettes.build();
            return;
        }

        if (waterEditor != 0) {
            waterControls();
            return;
        }

        view.heading("Inland water surfaces");
        view.row("River beds", () -> {
            waterEditor = 1;
            view.rebuildEditor();
        });
        view.row("River banks", () -> {
            waterEditor = 2;
            view.rebuildEditor();
        });
        view.row("Restore water defaults", () -> {
            waterSave(
                v -> new WaterSurfaces(WaterSurfaces.Treatment.bed(), WaterSurfaces.Treatment.bank(), v.overrides(),
                    v.policies(), v.bedOverrides()));
            view.rebuildEditor();
        });
        view.note(
            "Existing drafts start with water painting OFF. Restore water defaults enables both global treatments. Biome bank overrides are preserved.");
        if (session.draft().complete()) {
            view.heading("Coastal cliffs");
            String label = "Styled cliffs";
            if (session.draft().coast().cliffs().surfaces() == GenerationSettings.CliffSurface.BIOME) {
                label = "Biome surfaces";
            }

            view.row("Cliff surfaces: " + label, this::toggleCliffSurfaces);
            view.row("Cliff palettes", this::openCliffs);
        }

        view.heading("Surface shading");
        view.note(
            "Global surface-shading defaults. Existing mountain/windswept biomes inherit this treatment; other biomes can opt in under Surface.");
        rockControls(session.draft().mountain(), v -> session.edit(session.draft().withMountain(v)));
    }

    private void openCliffs() {

        view.remember();
        editingCliffs = true;
        view.rebuildEditor();
    }

    private void closeCliffs() {

        view.remember();
        editingCliffs = false;
        cliffPalettes.resetNavigation();
        view.rebuildEditor();
    }

    private void toggleCliffSurfaces() {

        var cliffs = session.draft().coast().cliffs();
        var next = GenerationSettings.CliffSurface.BIOME;
        if (cliffs.surfaces() == GenerationSettings.CliffSurface.BIOME) {
            next = GenerationSettings.CliffSurface.STYLED;
        }

        session.edit(session.draft().withCoast(session.draft().coast().withCliffs(
            new GenerationSettings.CliffHeights(cliffs.minimum(), cliffs.maximum(), next))));
        view.rebuildEditor();
    }

    private void shadingCopyButton() {

        view.row("Copy from...", () -> {
            view.remember();
            copyShading = true;
            shadingSource = null;
            view.rebuildEditor();
        });
    }

    private void shadingCopyPicker(String destination) {

        if (shadingSource == null) {
            view.heading("Copy surface shading from biome");
            view.note(
                "Destination: " + WorkbenchScreen.name(view.selectedBiome()) + ". Choose a source, then confirm.");
            view.row("< Cancel", () -> {
                copyShading = false;
                view.rebuildEditor();
            });
            for (String id : BiomeRelationships.defaults().group("catalogue").stream().sorted().toList()) {
                if (!id.equals(view.selectedBiome())) {
                    boolean custom = session.draft().surface().rocks().containsKey(
                        BiomeIds.canonical(id));
                    view.row(WorkbenchScreen.name(id) + (custom ? "" : " (global defaults)"), () -> {
                        view.remember();
                        shadingSource = id;
                        view.rebuildEditor();
                    });
                }
            }

            return;
        }

        view.heading("Copy surface shading?");
        view.note("From: " + WorkbenchScreen.name(shadingSource));
        view.note("To: " + WorkbenchScreen.name(view.selectedBiome()));
        view.note(
            "Replaces this biome's shading settings, including ON/OFF, palette, eligible ground and all shading controls.");
        view.note("Base surface, stepped snow, surface mixes and decorations stay unchanged.");
        if (!session.draft().surface().rocks().containsKey(
            BiomeIds.canonical(shadingSource))) {
            view.note(
                "Source inherits global defaults. These will be copied as an explicit override, opting this biome into that treatment.");
        }

        view.row("Yes, copy shading", () -> {
            var source = session.draft().surface().rocks().getOrDefault(
                BiomeIds.canonical(shadingSource), session.draft().mountain());
            session.edit(session.draft().withSurface(session.draft().surface().rock(destination, source)));
            copyShading = false;
            shadingSource = null;
            rockEditor = true;
            rockMaterial = -1;
            view.rebuildEditor();
        });
        view.row("No, choose another biome", () -> {
            shadingSource = null;
            view.rebuildEditor();
        });
        view.row("Cancel", () -> {
            copyShading = false;
            shadingSource = null;
            view.rebuildEditor();
        });
    }

    private void openRegionalPalettes() {

        view.remember();
        regionalEditor = true;
        regionalPalettes.reset();
        view.rebuildEditor();
    }

    private void closeRegionalPalettes() {

        view.remember();
        regionalEditor = false;
        view.rebuildEditor();
    }

    private record RockChoice(SurfaceEditor editor, RockSurfaceSettings current, Consumer<RockSurfaceSettings> save,
                              int slot, String id) implements Runnable {

        @Override
        public void run() {

            if (slot == -2) {
                var blocks = new ArrayList<>(current.ground());
                if (!blocks.remove(id)) {
                    blocks.add(id);
                }

                save.accept(current.ground(blocks));
            }
            else {
                save.accept(current.material(slot, id));
                editor.rockMaterial = -1;
            }

            editor.view.rebuildEditor();
        }
    }

    private void rockControls(RockSurfaceSettings current, Consumer<RockSurfaceSettings> save) {

        if (regionalEditor) {
            regionalPalettes.build(current, save);
            return;
        }

        if (rockMaterial != -1) {
            view.row("< Surface shading", () -> {
                rockMaterial = -1;
                view.rebuildEditor();
            });
            view.search(rockSearch, "Search block name or mod:block_id", value -> rockSearch = value);
            view.row("Search blocks", view::rebuildEditor);
            view.note(
                "All registered blocks, using their default states. Falling blocks, ice and plants retain their normal behaviour.");
            String query = rockSearch.trim().toLowerCase(Locale.ROOT);
            for (var id : BuiltInRegistries.BLOCK.keySet().stream().filter(
                id -> id.toString().contains(query) || BuiltInRegistries.BLOCK.getValue(
                    id).getName().getString().toLowerCase(Locale.ROOT).contains(query)).sorted(
                Comparator.comparing(Object::toString)).toList()) {
                var choice = new RockChoice(this, current, save, rockMaterial, id.toString());
                if (rockMaterial == -2) {
                    String mark = current.ground().contains(id.toString()) ? "[Selected] " : "";
                    view.row(mark + blockName(id) + " / " + id, choice);
                }
                else {
                    view.material(id, choice);
                }
            }

            return;
        }

        if (view.section() == WorkbenchSection.SURFACE) {
            shadingCopyButton();
        }

        view.row("Regional rock palettes", this::openRegionalPalettes);
        String treatment = WorkbenchRockSurfaceControls.treatmentLabel(current);
        view.row("Rock treatment: " + treatment, () -> {
            save.accept(current.with(14, (current.integer(14) + 1) % 7));
            view.rebuildEditor();
        });
        if (!session.draft().complete()) {
            view.note("Surface-shading treatment is active in the Complete terrain preset.");
        }

        view.row("Eligible ground: " + current.ground().size() + " selected", () -> {
            rockMaterial = -2;
            rockSearch = "";
            view.rebuildEditor();
        });
        view.note(
            "Only selected base/native surface materials are shaded. Empty selection disables painting. Selected: " + String.join(
                ", ", current.ground()));
        int mode = (int) Math.round(current.v(14));
        for (int slot = 0; slot < (mode == 0 ? 5 : 10); slot++) {
            if ((mode >= 1 && slot == 2) || (mode >= 2 && (slot == 6 || slot == 7))) {
                continue;
            }

            int selected = slot;
            view.row(WorkbenchRockSurfaceControls.materialLabel(mode, slot) + ": " + current.material(slot), () -> {
                rockMaterial = selected;
                rockSearch = "";
                view.rebuildEditor();
            });
        }

        view.row(current.enabled() ? "Surface shading: ON" : "Surface shading: OFF", () -> {
            save.accept(current.enabled(!current.enabled()));
            view.rebuildEditor();
        });
        if (current.v(14) < .5) {
            view.note(
                "Amount changes cliff coverage without lowering the minimum steepness. Other palette mixes can also paint gentler ground; set their amounts to zero for cliff-only shading.");
            view.number("Shading amount", (1 - current.v(0)) / 2, 0, 1,
                "Higher values shade more eligible steep faces. Preserves the existing cutoff in saved settings.",
                v -> {
                    RockSurfaceSettings latest;
                    if (view.section() == WorkbenchSection.MOUNTAINS) {
                        latest = session.draft().mountain();
                    }
                    else {
                        latest = session.draft().surface().rocks().get(BiomeIds.canonical(view.selectedBiome()));
                    }

                    save.accept(latest.with(0, 1 - 2 * v));
                }, v -> String.format(Locale.ROOT, "%.0f%%", 100 * v), () -> {
                    RockSurfaceSettings latest;
                    if (view.section() == WorkbenchSection.MOUNTAINS) {
                        latest = session.draft().mountain();
                    }
                    else {
                        latest = session.draft().surface().rocks().get(BiomeIds.canonical(view.selectedBiome()));
                    }

                    save.accept(latest.with(0, RockSurfaceSettings.defaults().v(0)));
                });
        }
        else if (current.v(14) >= 1.5) {
            view.note(
                "Overlapping slope preferences blend with coherent noise. Background rock remains eligible at every angle; no height bands.");
        }
        else {
            view.note(
                "Layered bedrock with broken weathering seams. Green hollows require gentle, sheltered ground; other flats remain rocky.");
        }

        if (current.woodlandFloor()) {
            view.note("Soil gathers in sheltered folds and on gentle shelves. Exposed shoulders favour turf.");
        }
        else if (current.screeCover()) {
            view.note("Open slopes carry scree. Hollows favour turf and steep ribs expose the rock palette.");
        }
        else if (current.hillsideCover()) {
            view.note(
                "Turf favours gentle ground. Sheltered surfaces occupy folds. The rock palette continues beneath both.");
        }
        else if (current.v(14) >= 2.5) {
            view.note(
                "Connected snowfields favour broad hollows and shelves; convex crests and steep faces remain rocky. Twenty nominal-height samples per active chunk/rule; no neighbour chunks loaded.");
        }

        for (int i : WorkbenchRockSurfaceControls.controls(mode)) {
            int index = i;
            view.number(WorkbenchRockSurfaceControls.controlLabel(current, i), current.v(i), RockSurfaceSettings.min(i),
                RockSurfaceSettings.max(i),
                WorkbenchRockSurfaceControls.controlHelp(current, i), v -> {
                    RockSurfaceSettings latest;
                    if (view.section() == WorkbenchSection.MOUNTAINS) {
                        latest = session.draft().mountain();
                    }
                    else {
                        latest = session.draft().surface().rocks().get(BiomeIds.canonical(view.selectedBiome()));
                    }

                    save.accept(latest.with(index, v));
                }, v -> WorkbenchRockSurfaceControls.display(index, v), () -> {
                    RockSurfaceSettings latest;
                    if (view.section() == WorkbenchSection.MOUNTAINS) {
                        latest = session.draft().mountain();
                    }
                    else {
                        latest = session.draft().surface().rocks().get(BiomeIds.canonical(view.selectedBiome()));
                    }

                    save.accept(latest.with(index, RockSurfaceSettings.defaults().v(index)));
                });
        }

        view.row("Restore shading defaults", () -> {
            save.accept(RockSurfaceSettings.defaults());
            view.rebuildEditor();
        });
        view.row("Restore original cyan-only treatment", () -> {
            save.accept(RockSurfaceSettings.defaults().with(1, 0).with(2, 0).with(3, 0).with(9, 0));
            view.rebuildEditor();
        });
    }

    private void noiseControls(SurfaceBook.Rule rule) {

        view.row("Selection: " + rule.selection(), this::cycleSelection);
        view.note("Cutoffs are noise values. A detail strength of zero disables detail.");
        noiseSlider(0, "Broad scale", rule.scale(), 4, 256, 12);
        noiseSlider(1, "Detail scale", rule.detailScale(), 2, 64, 8);
        noiseSlider(2, "Detail strength", rule.detailStrength(), 0, 1, 0);
        if (rule.selection() != SurfaceBook.Selection.ABOVE) {
            noiseSlider(3, "Low cutoff", rule.low(), -1, 1, -.4);
        }

        if (rule.selection() != SurfaceBook.Selection.BELOW) {
            noiseSlider(4, "High cutoff", rule.high(), -1, 1, .6);
        }
    }

    private void cycleSelection() {

        var rule = currentMixes().get(surfaceRule);
        var options = SurfaceBook.Selection.values();
        replaceMix(rule.selection(options[(rule.selection().ordinal() + 1) % options.length]));
        view.rebuildEditor();
    }

    private void noiseSlider(int index, String label, double value, double min, double max, double initial) {

        class Slider {

            void set(double amount) {

                replaceMix(currentMixes().get(surfaceRule).with(index, amount));
            }

            void reset() {

                set(initial);
            }

            String format(double amount) {

                return String.format(Locale.ROOT, "%.2f", amount);
            }
        }

        var slider = new Slider();
        view.number(label, value, min, max, "Below uses the low cutoff. Above uses the high cutoff. Outside uses both.",
            slider::set, slider::format, slider::reset);
    }

    private List<SurfaceBook.Rule> currentMixes() {

        String key = BiomeIds.canonical(view.selectedBiome());
        return rockMix ? terrestrial.rocks(key) : session.draft().surface().ground().rules(key);
    }

    private SurfaceBook.Rule currentRule() {

        return currentMixes().get(surfaceRule);
    }

    private TerrainConditions currentTerrain() {

        return currentMixes().get(surfaceRule).conditions();
    }

    private void saveTerrain(TerrainConditions settings) {

        replaceMix(currentMixes().get(surfaceRule).terrain(settings));
    }

    private void replaceMix(SurfaceBook.Rule rule) {

        var list = new ArrayList<>(currentMixes());
        list.set(surfaceRule, rule);
        surfaceRules(list);
    }

    private void duplicateMix() {

        insertMix(currentMixes().get(surfaceRule), surfaceRule + 1);
    }

    private void insertMix(SurfaceBook.Rule rule, int index) {

        var list = new ArrayList<>(currentMixes());
        if (list.size() >= 32) {
            return;
        }

        list.add(index, rule.duplicate());
        surfaceRules(list);
        surfaceRule = index;
        copyMix = false;
        terrainEditor.reset();
        view.rebuildEditor();
    }

    private void toggleMixCopy() {

        copyMix = !copyMix;
        view.rebuildEditor();
    }

    private void mixSources(String destination) {

        view.row("< Surface", this::toggleMixCopy);
        view.note("Choose a mix to append an independent copy to " + WorkbenchScreen.name(destination) + ".");
        var book = session.draft().surface().ground();
        var sources = new ArrayList<>(rockMix ? book.features().keySet() : book.biomes().keySet());
        Collections.sort(sources);
        for (String source : sources) {
            if (source.equals(destination)) {
                continue;
            }

            int index = 0;
            for (var mix : rockMix ? terrestrial.rocks(source) : book.rules(source)) {
                String label = WorkbenchScreen.name(source) + " / " + (++index) + ". " + mix.block();
                view.row(label, new Runnable() {

                    @Override
                    public void run() {

                        insertMix(mix, currentMixes().size());
                    }
                });
            }
        }
    }

    private void surfaceRules(List<SurfaceBook.Rule> rules) {

        if (rockMix) {
            terrestrial.rocks(rules);
            return;
        }

        session.edit(session.draft().withSurface(session.draft().surface().ground(
            session.draft().surface().ground().with(BiomeIds.canonical(view.selectedBiome()),
                rules))));
    }

    private void surfaceChange(UnaryOperator<SurfaceBook.Rule> change) {

        var list = new ArrayList<>(currentMixes());
        list.set(surfaceRule, change.apply(list.get(surfaceRule)));
        surfaceRules(list);
    }

    private void baseSurfaceChange(String key, UnaryOperator<SurfaceBook.Base> change) {

        var ground = session.draft().surface().ground();
        session.edit(session.draft().withSurface(
            session.draft().surface().ground(ground.base(key, change.apply(ground.base(key))))));
    }

    private void baseSurfacePicker(String key) {

        view.row("< Base surface", () -> {
            basePicker = 0;
            view.rebuildEditor();
        });
        view.row("Inherit", () -> {
            baseSurfaceChange(key, v -> basePicker == 1 ? v.top("") : v.filler(""));
            basePicker = 0;
            view.rebuildEditor();
        });
        view.search(baseSearch, "Search block name or mod:block_id", value -> baseSearch = value);
        view.row("Search blocks", view::rebuildEditor);
        String query = baseSearch.toLowerCase(Locale.ROOT);
        var ids = new ArrayList<>(BuiltInRegistries.BLOCK.keySet());
        ids.sort(Comparator.comparing(SurfaceEditor::blockName));
        for (var id : ids) {
            if (id.toString().contains(query) || blockName(id).toLowerCase(Locale.ROOT).contains(query)) {
                view.material(id, new BaseChoice(key, id.toString(), basePicker == 1, this));
            }
        }
    }

    private static String blockName(Identifier id) {

        return BuiltInRegistries.BLOCK.getValue(id).getName().getString();
    }

    private record BaseChoice(String key, String id, boolean top, SurfaceEditor editor) implements Runnable {

        @Override
        public void run() {

            editor.baseSurfaceChange(key, this::change);
            editor.basePicker = 0;
            editor.view.rebuildEditor();
        }

        private SurfaceBook.Base change(SurfaceBook.Base base) {

            return top ? base.top(id) : base.filler(id);
        }
    }

    private void pickMaterial(int index) {

        paletteIndex = index;
        surfaceMaterials = true;
        surfaceSearch = "";
        view.rebuildEditor();
    }

    private void addMaterial() {

        pickMaterial(ADD_MATERIAL);
    }

    private SurfaceBook.Rule selectedMaterial(SurfaceBook.Rule rule, String block) {

        if (paletteIndex == PRIMARY) {
            return rule.block(block);
        }

        var palette = rule.palette();
        if (palette == null) {
            return rule.palette(new SurfacePalette(75, 5, List.of(new Entry(block, 25))));
        }

        var entries = new ArrayList<>(palette.alternatives());
        if (paletteIndex == ADD_MATERIAL) {
            entries.add(new Entry(block, 25));
        }
        else {
            entries.set(paletteIndex, new Entry(block, entries.get(paletteIndex).weight()));
        }

        return rule.palette(new SurfacePalette(palette.primaryWeight(), palette.scale(), entries));
    }

    private void paletteControls(SurfaceBook.Rule rule) {

        var palette = rule.palette();
        var primary = new PaletteRow(PRIMARY);
        view.row("Material: " + rule.block(), primary::select);
        if (palette != null) {
            view.note("Weights are relative. Larger scales group a material into broader patches within this mix.");
            primary.weightControl(palette.primaryWeight());
            for (int i = 0; i < palette.alternatives().size(); i++) {
                var entry = palette.alternatives().get(i);
                var row = new PaletteRow(i);
                view.row("Material: " + entry.block(), row::select);
                row.weightControl(entry.weight());
                view.row("Remove " + entry.block(), row::remove);
            }

            view.number("Material scale", palette.scale(), 1, 256,
                "Changes the pattern inside the mix without moving its edges.",
                this::materialScale, SurfaceEditor::formatScale, this::resetMaterialScale);
        }

        if (palette == null || palette.alternatives().size() < SurfacePalette.MAX_ALTERNATIVES) {
            view.row("+ Add material", this::addMaterial);
        }
    }

    private static String formatScale(double value) {

        return String.format(Locale.ROOT, "%.2f", value);
    }

    private void materialScale(double scale) {

        var rule = currentRule();
        var p = rule.palette();
        replaceMix(rule.palette(new SurfacePalette(p.primaryWeight(), scale, p.alternatives())));
    }

    private void resetMaterialScale() {

        materialScale(5);
    }

    private final class PaletteRow {

        private final int index;

        private PaletteRow(int index) {

            this.index = index;
        }

        private void select() {

            pickMaterial(index);
        }

        private void remove() {

            var rule = currentRule();
            var p = rule.palette();
            var entries = new ArrayList<>(p.alternatives());
            entries.remove(index);
            SurfacePalette next = null;
            if (!entries.isEmpty()) {
                next = new SurfacePalette(p.primaryWeight(), p.scale(), entries);
            }

            replaceMix(rule.palette(next));
            view.rebuildEditor();
        }

        private void weightControl(int weight) {

            view.number("Material weight", weight, 1, 100, "75 and 25 give an approximate three-to-one split.",
                this::weight, this::formatWeight, this::resetWeight);
        }

        private String formatWeight(double value) {

            return Long.toString(Math.round(value));
        }

        private void resetWeight() {

            weight(index == PRIMARY ? 75 : 25);
        }

        private void weight(double value) {

            var rule = currentRule();
            var p = rule.palette();
            int weight = (int) Math.round(value);
            if (index == PRIMARY) {
                replaceMix(rule.palette(new SurfacePalette(weight, p.scale(), p.alternatives())));
                return;
            }

            var entries = new ArrayList<>(p.alternatives());
            entries.set(index, new Entry(entries.get(index).block(), weight));
            replaceMix(rule.palette(new SurfacePalette(p.primaryWeight(), p.scale(), entries)));
        }
    }

    private record MixChoice(SurfaceEditor editor, String block, boolean filter) implements Runnable {

        @Override
        public void run() {

            editor.surfaceChange(this::change);
            if (!filter) {
                editor.surfaceMaterials = false;
            }

            editor.view.rebuildEditor();
        }

        private SurfaceBook.Rule change(SurfaceBook.Rule rule) {

            if (!filter) {
                return editor.selectedMaterial(rule, block);
            }

            var ground = new ArrayList<>(rule.ground());
            if (!ground.remove(block) && ground.size() < 32) {
                ground.add(block);
            }

            return rule.ground(ground);
        }
    }

    public void buildBiome() {

        if (terrestrial.buildPage() || biomeSurfaces.buildPage()) {
            return;
        }

        if (waterEditor != 0) {
            waterControls();
            return;
        }

        String key = BiomeIds.canonical(view.selectedBiome());
        var rules = currentMixes();
        var rock = session.draft().surface().rocks().get(key);
        if (copyMix) {
            mixSources(key);
            return;
        }

        if (copyShading) {
            shadingCopyPicker(key);
            return;
        }

        if (basePicker != 0) {
            baseSurfacePicker(key);
            return;
        }

        if (rockEditor) {
            view.row("< Surface", () -> {
                rockEditor = false;
                copyShading = false;
                shadingSource = null;
                view.rebuildEditor();
            });
            rockControls(rock, v -> session.edit(session.draft().withSurface(session.draft().surface().rock(key, v))));
            return;
        }

        if (surfaceRule >= 0 && surfaceRule < rules.size()) {
            var rule = rules.get(surfaceRule);
            if (surfaceMaterials || surfaceGroundPicker) {
                view.row("< Surface mix", () -> {
                    surfaceMaterials = false;
                    surfaceGroundPicker = false;
                    view.rebuildEditor();
                });
                view.search(surfaceSearch, "Search block name or mod:block_id", value -> surfaceSearch = value);
                view.row("Search blocks", view::rebuildEditor);
                view.note(
                    surfaceGroundPicker ? "Select eligible ground blocks. Existing selections are preserved when searching." : "Uses default block states. Hover over unavailable blocks to see why.");
                String query = surfaceSearch.trim().toLowerCase(Locale.ROOT);
                for (var id : BuiltInRegistries.BLOCK.keySet().stream().filter(
                    id -> id.toString().contains(query) || BuiltInRegistries.BLOCK.getValue(
                        id).getName().getString().toLowerCase(Locale.ROOT).contains(query)).sorted(
                    Comparator.comparing(Object::toString)).toList()) {
                    String block = id.toString();
                    var choice = new MixChoice(this, block, surfaceGroundPicker);
                    if (surfaceGroundPicker) {
                        String mark = rule.ground().contains(block) ? "[ON] " : "[OFF] ";
                        view.row(mark + blockName(id) + " / " + id, choice);
                    }
                    else {
                        view.material(id, choice);
                    }
                }

                return;
            }

            view.row("< Surface", () -> {
                terrainEditor.reset();
                surfaceRule = -1;
                view.rebuildEditor();
            });
            view.row(rule.enabled() ? "Rule: ON" : "Rule: OFF", () -> {
                surfaceChange(v -> v.enabled(!v.enabled()));
                view.rebuildEditor();
            });
            paletteControls(rule);
            terrainEditor.build();
            if (rule.conditions().distribution() != Distribution.TERRAIN) {
                noiseControls(rule);
            }

            if (terrestrial.current() != null) {
                terrestrial.mixOptions(rockMix);
            }

            if (rule.target() == Target.SELECTED) {
                view.heading("Eligible ground");
                for (String id : rule.ground()) {
                    view.row("Remove: " + id, () -> {
                        surfaceChange(v -> {
                            var ground = new ArrayList<>(v.ground());
                            ground.remove(id);
                            return v.ground(ground);
                        });
                        view.rebuildEditor();
                    });
                }

                view.row("Choose eligible ground blocks", () -> {
                    surfaceGroundPicker = true;
                    surfaceSearch = "";
                    view.rebuildEditor();
                });
                view.note(
                    "Up to 32 selected blocks. Empty means no eligible ground. Submerged ground and block entities remain protected.");
            }

            if (rules.size() < 32) {
                view.row("Duplicate mix", this::duplicateMix);
            }

            view.row("Move rule up", () -> moveSurface(-1));
            view.row("Move rule down", () -> moveSurface(1));
            view.row("Remove rule", () -> {
                var list = new ArrayList<>(rules);
                list.remove(surfaceRule);
                surfaceRules(list);
                terrainEditor.reset();
                surfaceRule = -1;
                view.rebuildEditor();
            });
            return;
        }

        terrestrial.header();
        var treatment = terrestrial.current();
        if (treatment == null || treatment.mode() == Mode.REPLACE) {
            baseControls(key);
        }

        if (treatment == null || treatment.mode() != Mode.INHERIT) {
            mixList(false);
            if (treatment == null || treatment.mode() == Mode.REPLACE) {
                biomeSurfaces.build();
            }

            if (treatment != null && terrestrial.rockControls()) {
                mixList(true);
            }

            if (treatment != null && treatment.mode() == Mode.REPLACE) {
                terrestrial.snowControls();
            }
        }

        view.heading("Stepped snow");
        boolean snowEnabled = session.draft().surface().ground().steppedSnow(key);
        view.row("Stepped snow: " + (snowEnabled ? "ON" : "OFF"), () -> {
            session.edit(session.draft().withSurface(
                session.draft().surface().ground(session.draft().surface().ground().steppedSnow(key, !snowEnabled))));
            view.rebuildEditor();
        });
        view.note(
            "Defaults ON for Snowy Plains and Snowy Slopes. Restores exposed soil to snow and smooths snow caps; shading materials, ice and rock are not replaced. OFF leaves native snow behaviour.");
        view.heading("Water surface policy");
        waterPolicy(key, true);
        waterPolicy(key, false);
        view.note(
            "Automatic follows biome preservation tags and treatment switches. Paint overrides preservation tags and enables the treatment; normal water/terrain safety checks still apply.");
        view.note("Bed and bank palettes can independently inherit or be customised below.");
        view.heading("River beds");
        if (water().bedOverrides().containsKey(key)) {
            view.row("Configure river beds", () -> {
                waterEditor = 4;
                view.rebuildEditor();
            });
            view.row("Inherit global river beds", () -> {
                waterSave(v -> v.bedOverride(key, null));
                view.rebuildEditor();
            });
        }
        else {
            view.note("River beds inherit global defaults.");
            view.row("Customise river beds", () -> {
                waterSave(v -> v.bedOverride(key, v.beds()));
                waterEditor = 4;
                view.rebuildEditor();
            });
        }

        view.heading("River banks");
        if (session.draft().surface().ground().water().overrides().containsKey(key)) {
            view.row("Configure river banks", () -> {
                waterEditor = 3;
                view.rebuildEditor();
            });
            view.row("Inherit global river banks", () -> {
                waterSave(v -> v.override(key, null));
                view.rebuildEditor();
            });
        }
        else {
            view.note("River banks inherit global defaults.");
            view.row("Customise river banks", () -> {
                waterSave(v -> v.override(key, v.banks()));
                waterEditor = 3;
                view.rebuildEditor();
            });
        }

        if (treatment != null) {
            return;
        }

        view.heading("Surface shading");
        shadingCopyButton();
        if (rock == null) {
            view.note("Inherit global defaults and their existing mountain/windswept biome eligibility.");
            view.row("Customise surface shading", () -> {
                session.edit(
                    session.draft().withSurface(session.draft().surface().rock(key, session.draft().mountain())));
                rockEditor = true;
                view.rebuildEditor();
            });
        }
        else {
            view.row("Configure surface shading", () -> {
                rockEditor = true;
                view.rebuildEditor();
            });
            view.row("Restore global inheritance", () -> {
                session.edit(session.draft().withSurface(session.draft().surface().rock(key, null)));
                view.rebuildEditor();
            });
        }

        view.note(
            "Recipe Surface Patches remains a scatter brush and can overwrite this pass. Disable that brush when comparing the continuous preset.");
    }

    private void baseControls(String key) {

        view.heading("Base surface");
        var base = session.draft().surface().ground().base(key);
        view.row("Top block: " + (base.top().isEmpty() ? "Inherit" : base.top()), () -> {
            basePicker = 1;
            baseSearch = "";
            view.rebuildEditor();
        });
        view.row("Filler block: " + (base.filler().isEmpty() ? "Inherit" : base.filler()), () -> {
            basePicker = 2;
            baseSearch = "";
            view.rebuildEditor();
        });
        if (!base.filler().isEmpty()) {
            if (base.depth() < 0) {
                view.row("Filler depth: Inherit", () -> {
                    baseSurfaceChange(key, v -> v.depth(3));
                    view.rebuildEditor();
                });
            }
            else {
                view.number("Filler depth", base.depth(), 1, 16, "Blocks below the top block.",
                    v -> baseSurfaceChange(key, b -> b.depth((int) Math.round(v))),
                    v -> Integer.toString((int) Math.round(v)), () -> baseSurfaceChange(key, b -> b.depth(3)));
                view.row("Inherit filler depth", () -> {
                    baseSurfaceChange(key, v -> v.depth(-1));
                    view.rebuildEditor();
                });
            }
        }
        else {
            view.note("Filler depth: Inherit (choose a filler block to customise).");
        }

        if (!base.equals(SurfaceBook.Base.inherit())) {
            view.row("Inherit entire base surface", () -> {
                baseSurfaceChange(key, v -> SurfaceBook.Base.inherit());
                view.rebuildEditor();
            });
        }

        view.note(
            "Inherit uses the supplied native rule. Water treatments remain separate.");
    }

    private void mixList(boolean rockMix) {

        String key = BiomeIds.canonical(view.selectedBiome());
        var rules = rockMix ? terrestrial.rocks(key) : session.draft().surface().ground().rules(key);
        view.heading(rockMix ? "Rock mixes" : "Surface mixes");
        if (!rockMix && terrestrial.current() == null) {
            view.note("Loading the Forest preset replaces this biome's ground rules.");
            view.row("Load Forest podzol preset", () -> {
                this.rockMix = false;
                surfaceRules(List.of(SurfaceBook.Rule.forest()));
                surfaceRule = 0;
                view.rebuildEditor();
            });
        }

        var actions = new MixActions(rockMix, -1);
        view.row(rockMix ? "Add rock mix" : "Add surface mix", actions::add);

        if (rules.size() < 32) {
            view.row("Copy mix from another biome...", actions::copy);
        }

        view.note("First matching rule wins.");
        for (int i = 0; i < rules.size(); i++) {
            int index = i;
            var r = rules.get(i);
            view.row((i + 1) + ". " + (r.enabled() ? "[ON] " : "[OFF] ") + r.block(),
                new MixActions(rockMix, index)::open);
        }

        if (rules.isEmpty()) {
            view.note("No mixes. The base material is retained.");
        }
    }

    private final class MixActions {

        private final boolean rock;
        private final int index;

        MixActions(boolean rock, int index) {

            this.rock = rock;
            this.index = index;
        }

        void add() {

            rockMix = rock;
            insertMix(terrestrial.create(rock), currentMixes().size());
        }

        void copy() {

            rockMix = rock;
            toggleMixCopy();
        }

        void open() {

            rockMix = rock;
            surfaceRule = index;
            terrainEditor.reset();
            view.rebuildEditor();
        }
    }

    private void waterPolicy(String key, boolean bed) {

        var mode = water().mode(key, bed);
        String label = bed ? "Water beds" : "Water banks";
        view.row(label + ": " + mode.label(), () -> {
            waterSave(v -> v.mode(key, bed, v.mode(key, bed).next()));
            view.rebuildEditor();
        });
        Boolean tagged = view.waterPreserved(key, bed);
        if (tagged != null) {
            var effective = water().effective(key, bed, tagged);
            String treatment = effective.enabled() ? "Paint" : "Preserve";
            String source = " (explicit policy)";
            if (mode == WaterSurfaces.Mode.AUTOMATIC) {
                source = tagged ? " (biome tag)" : " (treatment setting)";
            }

            view.note(label + " effective: " + treatment + source);
        }
    }

    private WaterSurfaces water() {

        return session.draft().surface().ground().water();
    }

    private void waterSave(UnaryOperator<WaterSurfaces> f) {

        session.edit(session.draft().withSurface(
            session.draft().surface().ground(session.draft().surface().ground().water(f.apply(water())))));
    }

    private WaterSurfaces.Treatment waterTreatment() {

        if (waterEditor == 1) {
            return water().beds();
        }

        if (waterEditor == 2) {
            return water().banks();
        }

        if (waterEditor == 4) {
            return water().bed(BiomeIds.canonical(view.selectedBiome()));
        }

        return water().bank(BiomeIds.canonical(view.selectedBiome()));
    }

    private boolean editingWaterBed() {

        return waterEditor == 1 || waterEditor == 4;
    }

    private void waterChange(UnaryOperator<WaterSurfaces.Treatment> f) {

        waterSave(v -> {
            if (waterEditor == 1) {
                return v.beds(f.apply(v.beds()));
            }

            if (waterEditor == 2) {
                return v.banks(f.apply(v.banks()));
            }

            if (waterEditor == 4) {
                return v.bedOverride(BiomeIds.canonical(view.selectedBiome()),
                    f.apply(v.bed(BiomeIds.canonical(view.selectedBiome()))));
            }

            return v.override(BiomeIds.canonical(view.selectedBiome()),
                f.apply(v.bank(BiomeIds.canonical(view.selectedBiome()))));
        });
    }

    private void waterControls() {

        if (waterMaterial >= 0 || waterMaterial == -2) {
            view.row("< Water treatment", () -> {
                waterMaterial = -1;
                view.rebuildEditor();
            });
            view.search(waterSearch, "Search name or mod:block_id", value -> waterSearch = value);
            view.row("Search blocks", view::rebuildEditor);
            view.row(waterAllBlocks ? "Show all blocks: ON" : "Show all blocks: OFF", () -> {
                waterAllBlocks = !waterAllBlocks;
                view.rebuildEditor();
            });
            view.note(
                waterAllBlocks ? "Uses default block states. Unusual blocks may need support or behave differently underwater." : "Solid surface blocks, including installed mods. Enable Show all for other blocks.");
            String query = waterSearch.trim().toLowerCase(Locale.ROOT);
            var matches = BuiltInRegistries.BLOCK.keySet().stream().sorted(
                Comparator.comparing(Object::toString)).filter(id -> {
                var block = BuiltInRegistries.BLOCK.getValue(id);
                var state = block.defaultBlockState();
                return (waterAllBlocks || (state.isSolidRender() && !state.hasBlockEntity() && state.getFluidState().isEmpty()))
                    && (id.toString().contains(query) || block.getName().getString().toLowerCase(Locale.ROOT).contains(
                    query));
            }).toList();
            view.note(matches.size() + " matching blocks");
            for (var key : matches) {
                String id = key.toString();
                view.row(id, () -> {
                    waterChange(t -> waterMaterial == -2 ? t.add(id) : t.material(waterMaterial, id));
                    waterMaterial = -1;
                    view.rebuildEditor();
                });
            }

            return;
        }

        view.row("< Surface", () -> {
            waterEditor = 0;
            view.rebuildEditor();
        });
        String heading;
        if (waterEditor == 1) {
            heading = "Shared river beds";
        }
        else if (waterEditor == 2) {
            heading = "Global river banks";
        }
        else {
            heading = (editingWaterBed() ? "River beds: " : "River banks: ")
                + WorkbenchScreen.name(view.selectedBiome());
        }

        view.heading(heading);
        if (waterEditor == 3 || waterEditor == 4) {
            waterPolicy(BiomeIds.canonical(view.selectedBiome()), editingWaterBed());
        }

        var current = waterTreatment();
        view.row(current.enabled() ? "Water painting: ON" : "Water painting: OFF", () -> {
            waterChange(t -> t.enabled(!t.enabled()));
            view.rebuildEditor();
        });
        view.note(
            "Rivers and other non-marine surface water. Uses underlying geography in single-biome tests. In single-biome worlds, explicit Paint also includes marine terrain. Automatic retains marine protection. Terrain and water remain unchanged.");
        view.heading("Surface materials");
        for (int i = 0; i < current.materials().size(); i++) {
            int slot = i;
            view.row("Material " + (i + 1) + ": " + current.materials().get(i), () -> {
                waterMaterial = slot;
                view.rebuildEditor();
            });
            view.number("Material " + (i + 1) + " weight", current.weights().get(i), 0, 100,
                "Relative noise-band weight; zero disables this material. Actual area shares vary.",
                v -> waterChange(t -> t.weight(slot, (int) Math.round(v))), v -> Integer.toString((int) Math.round(v)),
                () -> waterChange(t -> {
                    int weight = 10;
                    if (slot < 3) {
                        WaterSurfaces.Treatment defaults;
                        if (editingWaterBed()) {
                            defaults = WaterSurfaces.Treatment.bed();
                        }
                        else {
                            defaults = WaterSurfaces.Treatment.bank();
                        }

                        weight = defaults.weights().get(slot);
                    }

                    return t.weight(slot, weight);
                }));
            if (current.materials().size() > 1) {
                view.row("Remove material " + (i + 1), () -> {
                    waterChange(t -> t.remove(slot));
                    view.rebuildEditor();
                });
            }
        }

        if (current.materials().size() < 32) {
            view.row("Add surface material", () -> {
                waterMaterial = -2;
                view.rebuildEditor();
            });
        }

        if (!editingWaterBed()) {
            view.heading("Bank extent");
            var shape = current.bankShape();
            view.row(shape.continuous() ? "Bank shape: Continuous" : "Bank shape: Faded coverage", () -> {
                waterChange(t -> t.bankShape(
                    new WaterSurfaces.BankShape(!t.bankShape().continuous(), t.bankShape().minWidth(),
                        t.bankShape().scale())));
                view.rebuildEditor();
            });
            if (shape.continuous()) {
                view.note(
                    "Continuous painting inside a smoothly varying width. Coverage 1 has no gaps. Height limits still apply; terrain stays unchanged.");
                view.number("Minimum bank width", shape.minWidth(), 1, 8,
                    "Blocks from water. Clamped to Bank reach if that is smaller.",
                    v -> waterChange(t -> t.bankShape(new WaterSurfaces.BankShape(true, v, t.bankShape().scale()))),
                    v -> String.format(Locale.ROOT, "%.1f", v),
                    () -> waterChange(t -> t.bankShape(new WaterSurfaces.BankShape(true, 4, t.bankShape().scale()))));
                view.number("Bank boundary scale", shape.scale(), 4, 128,
                    "Size of broad width variations and optional coverage gaps; independent of material patches.",
                    v -> waterChange(t -> t.bankShape(new WaterSurfaces.BankShape(true, t.bankShape().minWidth(), v))),
                    v -> Integer.toString((int) Math.round(v)), () -> waterChange(
                        t -> t.bankShape(new WaterSurfaces.BankShape(true, t.bankShape().minWidth(), 48))));
            }

            view.row("Load lush bank preset", () -> {
                waterChange(t -> WaterSurfaces.Treatment.lushBank());
                view.rebuildEditor();
            });
        }

        view.heading("Material patches and coverage");
        String[] labels = {"Patch size", "Coverage", "Paint depth", "Bank reach", "Bank height above water", "Edge detail size", "Edge detail strength"};
        double[] min = {4, 0, 1, 1, 0, 2, 0}, max = {128, 1, 4, 8, 6, 64, 1};
        String[] help = {"Broad patch scale in blocks. Larger gives larger material regions.", "Noise cutoff, not an exact percentage. Continuous banks: 1 fills the full band; lower values add gaps. Faded banks also thin outwards.", "Maximum existing solid blocks replaced downwards.", "Maximum horizontal distance from actual surface water.", "Maximum ground height above the top water or ice block.", "Scale of smaller bends in material boundaries. Smaller gives finer edge detail.", "Perturbs material boundaries. Zero restores the original smooth patches. Start around 0.2."};
        for (int i : editingWaterBed() ? new int[]{0, 5, 6, 1, 2} : new int[]{0, 5, 6, 1, 2, 3, 4}) {
            int index = i;
            view.number(labels[i], current.value(i), min[i], max[i], help[i], v -> waterChange(t -> t.with(index, v)),
                v -> {
                    if (index == 1 || index == 6) {
                        return String.format(Locale.ROOT, "%.2f", v);
                    }

                    return Integer.toString((int) Math.round(v));
                }, () -> waterChange(t -> t.with(index,
                    (editingWaterBed() ? WaterSurfaces.Treatment.bed() : WaterSurfaces.Treatment.bank()).value(
                        index))));
        }

        view.row("Restore treatment defaults", () -> {
            waterChange(t -> editingWaterBed() ? WaterSurfaces.Treatment.bed() : WaterSurfaces.Treatment.bank());
            view.rebuildEditor();
        });
    }

    private void moveSurface(int delta) {

        var list = new ArrayList<>(currentMixes());
        int target = surfaceRule + delta;
        if (target >= 0 && target < list.size()) {
            Collections.swap(list, surfaceRule, target);
            surfaceRule = target;
            surfaceRules(list);
        }

        view.rebuildEditor();
    }

}
