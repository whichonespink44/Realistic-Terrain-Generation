package com.whichonespink.rtg.workbench.editor.colour;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Supplier;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings.Field;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings.Mode;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.GrassVariation;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Exercises colour editor scopes, swatches and picker callbacks through a recording view.
 *
 * <p>Fixtures check inheritance, mode changes, grass variation and scoped resets. Recorded events
 * verify saving before picker navigation and retaining edits after failure or cancellation.
 * Swatch values are checked as data rather than rendered colours.</p>
 */
public final class ColourEditorTest {

    public static void run() {

        scopesAndResets();
        modesAndSwatches();
        pickerLifecycle();
        grassVariation();
    }

    private static void scopesAndResets() {

        Fixture f = new Fixture();
        GenerationSettings original = f.session.draft();
        f.view.section = WorkbenchSection.GLOBAL_COLOURS;
        f.build();
        check(f.view.inputs.size() == 7 && f.view.modes.isEmpty(), "Global fields have no policy buttons");
        f.view.inputs.get("Water").change.accept("#abcdef");
        check(f.session.draft().colours().own(null, Field.WATER).equals("#ABCDEF"), "Global hex normalisation");
        f.press("Scope: RTG global (next)");
        f.build();
        check(f.view.rows.containsKey("Scope: example (next)"), "Namespace cycle is sorted and deduplicated");
        f.view.inputs.get("Water").change.accept("#123456");
        check(f.session.draft().colours().own("example:*", Field.WATER).equals("#123456"), "Mod scope edit");
        f.view.section = WorkbenchSection.COLOURS;
        f.view.biome = "example:marsh";
        f.build();
        check(f.view.swatches.get("Water").equals("#123456"), "Biome inherits its mod colour");
        f.view.inputs.get("Water").change.accept("#654321");
        f.view.inputs.get("Grass").change.accept("#223344");
        check(f.session.draft().colours().own("example:*", Field.WATER).equals("#123456"), "Biome edit leaves mod intact");
        f.view.inputs.get("Water").inherit.run();
        check(f.session.draft().colours().rule("example:marsh", Field.WATER) == null, "Inherit removes only that rule");
        f.build();
        f.press("Grass variation: OFF");
        f.view.section = WorkbenchSection.GLOBAL_COLOURS;
        f.build();
        check(f.view.rows.containsKey("Scope: example (next)"), "Mod scope survives section changes");
        f.press("Clear overrides in this scope");
        check(!f.session.draft().colours().namespaces().containsKey("example")
            && f.session.draft().colours().grassVariation().get("example:marsh").enabled(), "Mod reset preserves grass variation");
        f.press("Scope: example (next)");
        f.build();
        check(f.view.rows.containsKey("Scope: minecraft (next)"), "Vanilla is included as a mod scope");
        f.press("Scope: minecraft (next)");
        f.build();
        f.press("Restore global defaults");
        check(f.session.draft().colours().global().equals(BiomeColourSettings.defaults().global())
                && f.session.draft().colours().grassVariation().get("example:marsh").enabled()
                && f.session.draft().colours().own("example:marsh", Field.GRASS).equals("#223344"),
            "Global reset preserves biome colours and variation");
        f.view.section = WorkbenchSection.COLOURS;
        f.build();
        f.press("Clear overrides in this scope");
        check(!f.session.draft().colours().biomes().containsKey("example:marsh")
                && !f.session.draft().colours().grassVariation().biomes().containsKey("example:marsh"),
            "Biome reset removes colours and grass variation together");
        check(f.session.draft().withColours(original.colours()).equals(original), "Other authoring groups stay unchanged");
        check(f.session.applied().equals(GenerationSettings.completePreset()),
            "Colour edits don't change applied settings");
    }

    private static void modesAndSwatches() {

        Fixture f = new Fixture();
        for (Field field : Field.values()) {
            List<Mode> sequence = new ArrayList<>(List.of(Mode.NATIVE, Mode.GLOBAL));
            if (field == Field.WATER) {
                sequence.add(Mode.STANDARD_WATER);
            }

            sequence.add(Mode.INHERIT);
            for (Mode expected : sequence) {
                f.build();
                f.view.modes.get(field.label).run();
                check(f.session.draft().colours().mode("minecraft:forest", field) == expected, "Mode sequence: " + field);
            }

            f.build();
            f.view.inputs.get(field.label).change.accept("#010203");
            f.build();
            f.view.modes.get(field.label).run();
            check(f.session.draft().colours().mode("minecraft:forest", field) == Mode.INHERIT,
                "Custom returns to inheritance: " + field);
        }

        f.view.biome = "example:marsh";
        f.view.nativeWater = 0x112233;
        f.build();
        check(f.view.swatches.get("Water").equals("#112233") && f.view.swatches.get("Grass") == null,
            "Native water has a live swatch while native grass stays unresolved");
        f.view.nativeWater = BiomeColourSettings.STANDARD_WATER;
        f.build();
        check(f.view.swatches.get("Water").equals("#13234B"), "Standard mod water follows global default");
        f.view.nativeWater = -1;
        f.build();
        check(f.view.swatches.get("Water") == null, "Missing native water stays unresolved");
    }

    private static void pickerLifecycle() {

        check(ColourEditor.validHex("#abcdef") && ColourEditor.validHex("#ABC123"), "Hex accepts either case");
        for (String value : List.of("", "abcdef", "#abc", "#1234567", "#12345g", " #123456")) {
            check(!ColourEditor.validHex(value), "Invalid hex: " + value);
        }

        Fixture f = new Fixture();
        f.build();
        f.view.inputs.get("Water").change.accept("#010203");
        f.view.inputs.get("Water").text = "#AABBCC";
        f.events.clear();
        f.press("Pick water colour");
        check(f.events.equals(List.of("save", "remember", "open")), "Save precedes scroll memory and picker opening");
        check(f.view.initial.equals("#AABBCC") && f.session.draft().colours().own("minecraft:forest", Field.WATER).equals("#010203"),
            "Unsubmitted hex seeds the picker without applying it");
        check(!f.session.needsLoad(), "Picker doesn't mark parent for reload");
        GenerationSettings beforeCancel = f.session.draft();
        f.view.accept = null;
        f.build();
        check(f.session.draft().equals(beforeCancel), "Cancelling without acceptance leaves colours unchanged");
        f.view.inputs.get("Water").text = "invalid";
        f.press("Pick water colour");
        check(f.view.initial.equals("#010203"), "Invalid input falls back to effective colour");
        f.events.clear();
        f.view.accept.accept("#123456");
        check(f.events.equals(List.of("save")) && !f.session.dirty()
                && f.session.draft().colours().own("minecraft:forest", Field.WATER).equals("#123456"),
            "Picker acceptance updates and saves the draft");
        f.build();
        f.view.inputs.get("Water").change.accept("#222222");
        f.failSave = true;
        f.events.clear();
        f.press("Pick water colour");
        check(f.events.equals(List.of("save")) && f.session.dirty(), "Failed save blocks opening and preserves draft");
        f.failSave = false;
        f.press("Pick water colour");
        f.failSave = true;
        f.view.accept.accept("#333333");
        check(f.session.dirty() && f.session.draft().colours().own("minecraft:forest", Field.WATER).equals("#333333"),
            "Failed acceptance save retains the new colour for retry");
        f.failSave = false;
        f.view.biome = "example:marsh";
        f.view.nativeWater = -1;
        f.build();
        f.press("Pick grass colour");
        check(f.view.initial == null, "Unresolved colour passes null to the picker's existing white fallback");
    }

    private static void grassVariation() {

        Fixture f = new Fixture();
        f.build();
        f.press("Grass variation: OFF");
        f.view.numbers.get("Variation strength").change.accept(.8);
        f.view.numbers.get("Patch size").change.accept(144);
        f.view.numbers.get("Patch balance").change.accept(.2);
        GrassVariation value = f.session.draft().colours().grassVariation().get("minecraft:forest");
        check(value.enabled() && value.strength() == .8 && value.scale() == 144 && value.balance() == .2,
            "Consecutive grass callbacks preserve earlier edits");
        f.view.numbers.get("Patch size").reset.run();
        value = f.session.draft().colours().grassVariation().get("minecraft:forest");
        check(value.scale() == GrassVariation.defaults().scale() && value.strength() == .8, "Slider reset is scoped");
        f.build();
        f.events.clear();
        f.press("Variation colour: " + value.colour());
        check(f.events.equals(List.of("save", "remember", "open")) && f.view.initial.equals(value.colour()),
            "Variation picker follows the same save ordering");
        f.view.accept.accept("#445566");
        check(f.session.draft().colours().grassVariation().get("minecraft:forest").colour().equals("#445566"),
            "Variation picker acceptance edits the variation colour");
        f.build();
        f.press("Reset grass variation");
        check(f.session.draft().colours().grassVariation().get("minecraft:forest").equals(GrassVariation.defaults())
                && f.session.draft().colours().grassVariation().biomes().containsKey("minecraft:forest"),
            "Variation reset writes defaults rather than removing the entry");
    }

    private static final class Fixture {

        final List<String> events = new ArrayList<>();
        boolean failSave;
        final WorkbenchEditingSession session = new WorkbenchEditingSession(() -> 0, this::write);
        final View view = new View(events);
        final ColourEditor editor = new ColourEditor(session, view);

        Fixture() {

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

                    return GenerationSettings.completePreset();
                }
            });
        }

        void write(long seed, GenerationSettings settings) throws IOException {

            events.add("save");
            if (failSave) {
                throw new IOException("Test save failure");
            }
        }

        void build() {

            view.inputs.clear();
            view.rows.clear();
            view.modes.clear();
            view.numbers.clear();
            view.swatches.clear();
            editor.build();
        }

        void press(String label) {

            check(view.rows.containsKey(label), "Missing control: " + label);
            view.rows.get(label).run();
        }
    }

    private static final class Input implements Supplier<String> {

        String text;
        final Consumer<String> change;
        final Runnable inherit;

        Input(String own, Consumer<String> change, Runnable inherit) {

            text = own == null ? "" : own;
            this.change = change;
            this.inherit = inherit;
        }

        @Override
        public String get() {

            return text;
        }
    }

    private record NumberControl(DoubleConsumer change, Runnable reset) {

    }

    private static final class View implements ColourEditorView {

        final List<String> events;
        final Map<String, Input> inputs = new LinkedHashMap<>();
        final Map<String, Runnable> rows = new LinkedHashMap<>();
        final Map<String, Runnable> modes = new LinkedHashMap<>();
        final Map<String, NumberControl> numbers = new LinkedHashMap<>();
        final Map<String, String> swatches = new LinkedHashMap<>();
        String biome = "forest", field, initial;
        int nativeWater = BiomeColourSettings.STANDARD_WATER;
        WorkbenchSection section = WorkbenchSection.COLOURS;
        Consumer<String> accept;

        View(List<String> events) {

            this.events = events;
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
        public List<String> availableBiomeIds() {

            return List.of("forest", "example:marsh", "example:grove", "minecraft:plains");
        }

        @Override
        public int nativeWater(String biome) {

            return nativeWater;
        }

        @Override
        public void colourLabel(String label, String effective) {

            field = label.substring(0, label.indexOf(" / "));
            swatches.put(field, effective);
        }

        @Override
        public Supplier<String> colourInput(String label, String own, Consumer<String> change, Runnable inherit) {

            Input input = new Input(own, change, inherit);
            inputs.put(label, input);
            return input;
        }

        @Override
        public void openColourPicker(String label, String initial, Consumer<String> accept) {

            events.add("open");
            this.initial = initial;
            this.accept = accept;
        }

        @Override
        public void row(String title, Runnable action) {

            rows.put(title, action);
            if (title.startsWith("Mode: ")) {
                modes.put(field, action);
            }
        }

        @Override
        public void number(String label, double value, double min, double max, String help, DoubleConsumer change,
                           DoubleFunction<String> format, Runnable reset) {

            numbers.put(label, new NumberControl(change, reset));
        }

        @Override
        public void remember() {

            events.add("remember");
        }

        @Override
        public void rebuildEditor() {

        }

        @Override
        public void heading(String text) {

        }

        @Override
        public void note(String text) {

        }

        @Override
        public void select(WorkbenchSection section) {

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
