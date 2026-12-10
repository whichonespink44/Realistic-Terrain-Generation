package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import net.minecraft.IdentifierException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.BrushOptions;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterPlacementSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverageSettings;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits patch-brush distribution, weighted materials and feature-specific options.
 *
 * <p>The brush type selects the applicable controls and defaults. Updates replace typed settings
 * on the current brush through RecipeEditor, preserving the rest of the recipe.</p>
 *
 * <p>Material search and add-variant state are shared with other brush families. Individual
 * resets use the relevant feature or shared option default rather than resetting the whole brush.</p>
 */
final class PatchBrushEditor {

    private final WorkbenchEditingSession session;
    private final RecipeEditorView view;
    private final RecipeEditor recipeEditor;
    private final BrushMaterialPickerState materialPicker;

    PatchBrushEditor(WorkbenchEditingSession session, RecipeEditorView view, RecipeEditor recipeEditor,
                     BrushMaterialPickerState materialPicker) {

        this.session = session;
        this.view = view;
        this.recipeEditor = recipeEditor;
        this.materialPicker = materialPicker;
    }

    private Brush brush() {

        return recipeEditor.brush();
    }

    private void brush(Brush value) {

        recipeEditor.brush(value);
    }

    void build(Brush b) {

        var settings = b.settings(PatchSettings.class);
        var defaults = PatchBrushes.create(b.type());
        if (materialPicker.addingVariant) {
            view.row("< Brush settings", () -> {
                view.remember();
                materialPicker.addingVariant = false;
                view.rebuildEditor();
            });
            var search = view.textInput("Search materials", materialPicker.search, 128, "Search name or mod:block_id", value -> materialPicker.search = value);
            view.row("Search blocks", view::rebuildEditor);
            String query = materialPicker.search.trim().toLowerCase(Locale.ROOT);
            for (String id : PatchBrushes.materials(b.type())) {
                var block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));
                if (!id.contains(query) && !block.getName().getString().toLowerCase(Locale.ROOT).contains(query)) {
                    continue;
                }

                view.row(block.getName().getString() + " (" + id + ")", () -> {
                    view.remember();
                    var q = brush();
                    var list = new ArrayList<>(q.settings(PatchSettings.class).variants());
                    if (list.size() < 64) {
                        list.add(new WeightedBlock(id, 50));
                    }

                    brush(q.withSettings(q.settings(PatchSettings.class).variants(list)));
                    materialPicker.addingVariant = false;
                    view.rebuildEditor();
                });
            }

            return;
        }

        if (b.type().equals("rtg:layer_cover")) {
            view.row(settings.snowCoverage().enabled() ? "Mode: Coverage" : "Mode: Scattered patches",
                this::toggleSnowCoverage);
            if (settings.snowCoverage().enabled()) {
                view.note("Checks every ground column after decoration. Fills gaps and thickens snow to the selected layer range in cold biomes; plants and thicker snow are preserved. Vanilla still covers exposed clearings.");
                view.note("Attempts, scatter and patch-strength controls apply only to scattered mode. Placement filters and water-edge restrictions still apply.");
                view.number("Snow coverage", settings.snowCoverage().amount(), 0, 1,
                    "0: none. 1: every eligible position. Intermediate values select smooth patches, not an exact area percentage.",
                    this::snowCoverageAmount, PatchBrushEditor::coverageLabel, this::resetSnowCoverageAmount);
                view.number("Coverage patch scale", settings.snowCoverage().scale(), 8, 512,
                    "Larger values produce broader snowy and bare patches. Scale is in blocks.",
                    this::snowCoverageScale, PatchBrushEditor::scaleLabel, this::resetSnowCoverageScale);
                patchNumber("Minimum layers added", PatchSettings::minSize, settings.minSize(), 1, 8,
                    defaults.settings(PatchSettings.class).minSize());
                patchNumber("Maximum layers added", PatchSettings::maxSize, settings.maxSize(), 1, 8,
                    defaults.settings(PatchSettings.class).maxSize());
                return;
            }
        }

        view.note(
            "Each attempt scatters candidates around a patch centre. Earlier brushes keep their occupied space. Weights choose materials per candidate.");
        if (b.type().equals("rtg:ground_cover")) {
            view.note(
                "Registered ground plants and carpets, including bushes, flowers, litter and moss. Normal survival applies; aquatic/ceiling plants need their specialist brushes. Berry bushes start at age 2-3; saplings can grow normally.");
        }

        if (b.type().equals("rtg:leaf_litter")) {
            view.note(
                "Leaf litter, wildflowers and pink petals. Amount is 1-4 flat segments per block; no trees are placed.");
        }

        if (b.type().equals("rtg:carpets")) {
            view.note(
                "Choose carpets in Add material. Placement filters > Allowed ground controls the supporting blocks; blank permits any valid dry surface. Existing plants are preserved.");
        }

        if (b.type().equals("rtg:hanging_moss")) {
            view.note("Hangs beneath leaves or logs up to 32 blocks above ground. Materials must be hanging-moss blocks. Existing plants are preserved; lengths may shorten to fit.");
        }

        if (b.type().equals("rtg:giant_mushrooms")) {
            view.note("Weighted materials choose caps. Red mushroom blocks form domes; other full blocks form flat caps. Stems use mushroom stem blocks. Height is capped at 16; occupied footprints are skipped.");
        }

        if (b.type().equals("rtg:mushrooms")) {
            view.note(
                "Uses natural survival rules: mushrooms need sufficiently dark ground, or a suitable mushroom substrate such as podzol.");
        }

        if (b.type().equals("rtg:surface_patches")) {
            view.note(
                "Replaces exposed soil only, one block deep. Put this before ground cover and flowers. Water-edge mode checks nearby real water.");
        }

        if (b.type().equals("rtg:boulders")) {
            view.note(
                "Legacy RTG boulders: three size-zero blobs, negative X/Z and downward drift. Replaces vegetation/water, preserves solid ground. Y60-255.");
        }

        if (b.type().equals("rtg:bamboo")) {
            view.note("Places complete bamboo stalks with leafy tips. Only bamboo stalk blocks are eligible. Existing plants are preserved; mature tips stop further growth.");
        }

        if (b.type().equals("rtg:sugar_cane")) {
            view.note(
                "Ordinary or tall jungle cane. Water creation is optional and requires an enclosed, supported soil cell.");
        }

        specialistControls(b);
        view.number("Attempts / chunk", b.attempts(), 0, 32, "Patch centres per chunk before noise filtering.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(v, q.patchScale(), q.patchStrength())));
        }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(defaults.attempts(), q.patchScale(), q.patchStrength())));
        });
        view.number("Patch scale", b.patchScale(), 8, 512, "Noise scale in blocks.", v -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), v, q.patchStrength())));
        }, v -> "" + (int) v, () -> {
            var q = brush();
            brush(q.distribution(new BrushDistribution(q.attempts(), 64, q.patchStrength())));
        });
        view.number("Patch strength", b.patchStrength(), 0, 1, "0: uniform patches. 1: strong noise filtering and gaps.",
            v -> {
                var q = brush();
                brush(q.distribution(new BrushDistribution(q.attempts(), q.patchScale(), v)));
            }, v -> String.format(Locale.ROOT, "%.2f", v), () -> {
                var q = brush();
                brush(q.distribution(
                    new BrushDistribution(q.attempts(), q.patchScale(), defaults.patchStrength())));
            });
        patchNumber("Scatter radius", PatchSettings::spread, settings.spread(), 0, 8,
            defaults.settings(PatchSettings.class).spread());
        patchNumber("Candidates / attempt", PatchSettings::samples, settings.samples(), 1, 64,
            defaults.settings(PatchSettings.class).samples());
        boolean column = b.type().equals("rtg:bamboo") || b.type().equals("rtg:kopjes") || b.type().equals("rtg:sugar_cane") || b.type().equals("rtg:cactus") || b.type().equals(
            "rtg:vines") || b.type().equals("rtg:giant_mushrooms") || b.type().equals("rtg:hanging_moss") || b.type().equals("rtg:aquatic_vegetation");
        boolean layer = b.type().equals("rtg:layer_cover"), sponge = b.type().equals("rtg:sponges");
        if (column || layer || sponge || b.type().equals("rtg:leaf_litter") || b.type().equals(
            "rtg:flowers") || b.type().equals("rtg:ground_cover")) {
            String label;
            int limit;
            if (layer) {
                label = "layers added";
                limit = 8;
            }
            else if (sponge) {
                label = "radius";
                limit = 3;
            }
            else if (b.type().equals("rtg:kopjes")) {
                label = "outcrop scale";
                limit = 6;
            }
            else if (b.type().equals("rtg:giant_mushrooms")) {
                label = "stem height";
                limit = 16;
            }
            else if (b.type().equals("rtg:hanging_moss")) {
                label = "hanging length";
                limit = 16;
            }
            else if (column) {
                label = "height / length";
                limit = 32;
            }
            else {
                label = "segments";
                limit = 4;
            }

            int minimum = 1;
            if (b.type().equals("rtg:giant_mushrooms")) {
                minimum = 3;
            }
            else if (b.type().equals("rtg:kopjes")) {
                minimum = 2;
            }
            patchNumber("Minimum " + label, PatchSettings::minSize, settings.minSize(), minimum, limit,
                defaults.settings(PatchSettings.class).minSize());
            patchNumber("Maximum " + label, PatchSettings::maxSize, settings.maxSize(), minimum, limit,
                defaults.settings(PatchSettings.class).maxSize());
            if (b.type().equals("rtg:flowers") || b.type().equals("rtg:ground_cover")) {
                view.note("Segments apply only to litter, petals and ground flowers; other plants keep their normal shape.");
            }
        }

        if (b.type().equals("rtg:boulders")) {
            view.note("Legacy shape is fixed: old width, height and burial values are ignored.");
            patchNumber("Chance: one in", PatchSettings::boulderChance, settings.boulder().chance(), 1, 100, 10);
            view.row("Restore old RTG boulder defaults", () -> {
                var q = brush();
                var d = PatchBrushes.create("rtg:boulders");
                brush(new Brush(q.id(), q.name(), q.type(), q.enabled(), d.distribution(),
                    d.settings()).target(q.target()).filters(q.distribution().filters()));
                view.rebuildEditor();
            });
        }

        if (b.type().equals("rtg:firefly_bush")) {
            view.note(
                "Buried bushes sit directly beneath the existing surface on soil. Cover suppresses vanilla bush sounds; particles remain vanilla-controlled.");
            view.row(settings.fireflyBush().burial() > 0 ? "Bury beneath surface: ON" : "Bury beneath surface: OFF", () -> {
                var q = brush();
                brush(q.withSettings(q.settings(PatchSettings.class).burial(q.settings(PatchSettings.class).fireflyBush().burial() > 0 ? 0 : 1)));
                view.rebuildEditor();
            });
        }

        view.row(settings.waterEdge() ? "Water edges only: ON" : "Water edges only: OFF", () -> {
            var q = brush();
            brush(q.withSettings(q.settings(PatchSettings.class).edge(!q.settings(PatchSettings.class).waterEdge())));
            view.rebuildEditor();
        });
        view.heading("Weighted materials");
        for (int i = 0; i < settings.variants().size(); i++) {
            int index = i;
            var v = settings.variants().get(i);
            view.number(v.block() + " weight", v.weight(), 0, 100, "Relative selection weight; zero disables this material.",
                n -> {
                    var q = brush();
                    var list = new ArrayList<>(q.settings(PatchSettings.class).variants());
                    list.set(index, new WeightedBlock(list.get(index).block(), (int) Math.round(n)));
                    brush(q.withSettings(q.settings(PatchSettings.class).variants(list)));
                }, n -> "" + (int) Math.round(n), () -> {
                    var q = brush();
                    var list = new ArrayList<>(q.settings(PatchSettings.class).variants());
                    list.set(index, new WeightedBlock(list.get(index).block(), 50));
                    brush(q.withSettings(q.settings(PatchSettings.class).variants(list)));
                });
            view.row("Remove " + v.block(), () -> {
                var q = brush();
                var list = new ArrayList<>(q.settings(PatchSettings.class).variants());
                list.remove(index);
                brush(q.withSettings(q.settings(PatchSettings.class).variants(list)));
                view.rebuildEditor();
            });
        }

        view.row("Add material", () -> {
            view.remember();
            materialPicker.search = "";
            materialPicker.addingVariant = true;
            view.rebuildEditor();
        });
    }

    private void toggleSnowCoverage() {

        var q = brush();
        var settings = q.settings(PatchSettings.class);
        var coverage = settings.snowCoverage();
        brush(q.withSettings(settings.snowCoverage(
            new SnowCoverageSettings(!coverage.enabled(), coverage.amount(), coverage.scale()))));
        view.rebuildEditor();
    }

    private void snowCoverageAmount(double value) {

        var q = brush();
        var settings = q.settings(PatchSettings.class);
        var coverage = settings.snowCoverage();
        brush(q.withSettings(settings.snowCoverage(
            new SnowCoverageSettings(coverage.enabled(), value, coverage.scale()))));
    }

    private void snowCoverageScale(double value) {

        var q = brush();
        var settings = q.settings(PatchSettings.class);
        var coverage = settings.snowCoverage();
        brush(q.withSettings(settings.snowCoverage(
            new SnowCoverageSettings(coverage.enabled(), coverage.amount(), value))));
    }

    private void resetSnowCoverageAmount() {

        snowCoverageAmount(SnowCoverageSettings.defaults().amount());
    }

    private void resetSnowCoverageScale() {

        snowCoverageScale(SnowCoverageSettings.defaults().scale());
    }

    private static String coverageLabel(double value) {

        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String scaleLabel(double value) {

        return Integer.toString((int) value);
    }

    @FunctionalInterface
    private interface OptionNumberEdit {

        BrushOptions apply(BrushOptions options, int value);
    }

    @FunctionalInterface
    private interface OptionBooleanEdit {

        BrushOptions apply(BrushOptions options, boolean value);
    }

    private void optionNumber(String label, OptionNumberEdit edit, ToIntFunction<BrushOptions> read,
                              int min, int max) {

        view.number(label, read.applyAsInt(brush().settings(PatchSettings.class).options()), min, max,
            "Specialist placement control.", v -> {
                var q = brush();
                brush(q.withSettings(q.settings(PatchSettings.class).options(
                    edit.apply(q.settings(PatchSettings.class).options(), (int) Math.round(v)))));
            }, v -> Integer.toString((int) Math.round(v)), () -> {
                int reset = read.applyAsInt(BrushOptions.defaults());
                var q = brush();
                brush(q.withSettings(q.settings(PatchSettings.class).options(edit.apply(q.settings(PatchSettings.class).options(), reset))));
            });
    }

    private void optionToggle(String label, OptionBooleanEdit edit, Predicate<BrushOptions> read) {

        boolean on = read.test(brush().settings(PatchSettings.class).options());
        view.row(label + (on ? ": ON" : ": OFF"), () -> {
            var q = brush();
            var options = q.settings(PatchSettings.class).options();
            brush(q.withSettings(q.settings(PatchSettings.class).options(edit.apply(options, !read.test(options)))));
            view.rebuildEditor();
        });
    }

    private void specialistControls(Brush b) {

        var o = b.settings(PatchSettings.class).options();
        String type = b.type();
        if (type.equals("rtg:cactus")) {
            optionToggle("Convert soil to sand", BrushOptions::convertSoil, BrushOptions::convertSoil);
            view.row("Replacement soil: " + o.soil(), () -> {
                var q = brush();
                var options = q.settings(PatchSettings.class).options();
                brush(q.withSettings(q.settings(PatchSettings.class).options(
                    options.soil(options.soil().equals("minecraft:sand") ? "minecraft:red_sand" : "minecraft:sand"))));
                view.rebuildEditor();
            });
            view.note("Conversion replaces suitable dirt/grass only, after the entire cactus passes clearance checks.");
        }

        if (type.equals("rtg:crops")) {
            optionToggle("Create farmland", BrushOptions::convertSoil, BrushOptions::convertSoil);
            optionToggle("Create irrigation water", BrushOptions::createWater, BrushOptions::createWater);
            optionNumber("Minimum crop age", BrushOptions::minAge, BrushOptions::minAge, 0, 7);
            optionNumber("Maximum crop age", BrushOptions::maxAge, BrushOptions::maxAge, 0, 7);
            view.note(
                "Without farmland creation, targets existing farmland only. Ages clamp to each crop's native maximum. Unirrigated farmland may dry naturally.");
        }

        if (type.equals("rtg:sugar_cane")) {
            optionToggle("Create water when needed", BrushOptions::createWater, BrushOptions::createWater);
        }

        if (type.equals("rtg:aquatic_vegetation") || type.equals("rtg:sponges")) {
            optionNumber("Minimum water depth", BrushOptions::minDepth, BrushOptions::minDepth,
                1, UnderwaterPlacementSettings.MAX_WATER_DEPTH);
            optionNumber("Maximum water depth", BrushOptions::maxDepth, BrushOptions::maxDepth,
                1, UnderwaterPlacementSettings.MAX_WATER_DEPTH);
            view.note("Up to 128 blocks covers seabeds down to Y-64 at normal sea level.");
            view.note("Uses open source-water columns. Height controls kelp; seagrass retains its native height.");
        }

        if (type.equals("rtg:sponges")) {
            optionToggle("Absorb surrounding water", BrushOptions::absorb, BrushOptions::absorb);
            view.note(
                "Wet sponges preserve surrounding water by default. Absorption removes up to 64 nearby water cells within safe generation bounds, leaving wet sponges.");
        }

        if (type.equals("rtg:layer_cover")) {
            view.note(
                "Snow layers only for this first pass. Adds to existing layers up to eight; does not snow-log plants. Native melting and snowfall still apply.");
        }

        if (type.equals("rtg:vines") || type.equals("rtg:cobwebs")) {
            optionNumber("Attachment search height", BrushOptions::searchHeight, BrushOptions::searchHeight, 0, 32);
            if (type.equals("rtg:cobwebs")) {
                optionNumber("Required neighbours", BrushOptions::minAttachment, BrushOptions::minAttachment, 1, 6);
            }

            view.note(
                "Attachment block or #tag; blank uses suitable solid blocks (webs also accept leaves). Vines require a supporting side face.");
            var box = view.textInput("Attachment filter", o.attachment(), 256, null, null);
            view.row("Set attachment filter", () -> {
                try {
                    var q = brush();
                    brush(q.withSettings(
                        q.settings(PatchSettings.class).options(q.settings(PatchSettings.class).options().attachment(box.get().trim()))));
                    session.error("");
                    view.rebuildEditor();
                }
                catch (IllegalArgumentException | IdentifierException e) {
                    session.error("Invalid attachment filter: " + e.getMessage());
                }
            });
        }
    }

    @FunctionalInterface
    private interface PatchEdit {

        PatchSettings apply(PatchSettings settings, int value);
    }

    private void patchNumber(String label, PatchEdit edit, int value, int min, int max, int reset) {

        view.number(label, value, min, max, "Bounded placement setting; unsuitable candidates are skipped.", v -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(PatchSettings.class), (int) Math.round(v))));
        }, v -> "" + (int) Math.round(v), () -> {
            var q = brush();
            brush(q.withSettings(edit.apply(q.settings(PatchSettings.class), reset)));
        });
    }

}
