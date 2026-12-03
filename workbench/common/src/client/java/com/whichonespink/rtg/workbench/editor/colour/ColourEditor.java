package com.whichonespink.rtg.workbench.editor.colour;

import java.util.ArrayList;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.UnaryOperator;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.GrassVariation;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

/**
 * Edits biome colours at global, mod and individual biome scopes.
 *
 * <p>The shared session holds the colour draft. This editor resolves inherited values for display
 * and owns the selected mod scope. ColourEditorView supplies native biome colours and the colour
 * picker screen.</p>
 *
 * <p>Clearing a local colour restores inheritance. Picker navigation saves the draft first so the
 * child editor and the returning screen work from the same saved settings.</p>
 */
public final class ColourEditor {

    private final WorkbenchEditingSession session;
    private final ColourEditorView view;
    private String colourNamespace;

    public ColourEditor(WorkbenchEditingSession session, ColourEditorView view) {

        this.session = session;
        this.view = view;
    }

    public static boolean validHex(String value) {

        return value.matches("#[0-9a-fA-F]{6}");
    }

    private void setColour(String target, BiomeColourSettings.Field field, String value) {

        session.edit(session.draft().withColours(session.draft().colours().with(target, field, value)));
    }

    public void build() {

        boolean defaults = view.section() == WorkbenchSection.GLOBAL_COLOURS;
        boolean global = defaults && colourNamespace == null;
        String scope = BiomeIds.canonical(view.selectedBiome());
        if (defaults) {
            scope = null;
            if (!global) {
                scope = colourNamespace + ":*";
            }
        }

        final String target = scope;
        if (defaults) {
            view.row("Scope: " + (global ? "RTG global" : colourNamespace) + " (next)", this::nextColourNamespace);
            view.note("Mod defaults apply to its biomes unless overridden individually.");
        }

        view.note("Inherit follows defaults. Native preserves the original biome behaviour.");
        for (var field : BiomeColourSettings.Field.values()) {
            var own = session.draft().colours().own(target, field);
            int nativeWater = -1;
            if (!defaults) {
                nativeWater = view.nativeWater(target);
            }

            var resolved = session.draft().colours().resolve(target, field, nativeWater);
            Integer displayRgb = resolved.rgb();
            if (displayRgb == null && !defaults && field == BiomeColourSettings.Field.WATER && nativeWater != -1) {
                displayRgb = nativeWater & 0xffffff;
            }

            String effective = displayRgb == null ? null : String.format(Locale.ROOT, "#%06X", displayRgb);
            view.colourLabel(field.label + " / " + session.draft().colours().mode(target, field).label, effective);
            var input = view.colourInput(field.label, own, value -> {
                setColour(target, field, value);
                view.rebuildEditor();
            }, () -> {
                setColour(target, field, null);
                view.rebuildEditor();
            });
            view.note(resolved.source() + (effective == null ? "" : " / " + effective));
            if (!global) {
                view.row("Mode: " + session.draft().colours().mode(target, field).label + " (next)",
                    new Runnable() {
                        @Override
                        public void run() {

                            cycleColourMode(target, field);
                        }
                    });
            }

            view.row("Pick " + field.label.toLowerCase(Locale.ROOT) + " colour", () -> {
                if (session.save()) {
                    view.remember();
                    String initial = validHex(input.get()) ? input.get() : effective;
                    view.openColourPicker(field.label, initial, value -> {
                        setColour(target, field, value);
                        session.save();
                    });
                }
            });
        }

        if (!defaults) {
            view.heading("Grass colour variation");
            var variation = session.draft().colours().grassVariation().get(target);
            view.row(variation.enabled() ? "Grass variation: ON" : "Grass variation: OFF", () -> {
                grassVariation(target, v -> v.enabled(!v.enabled()));
                view.rebuildEditor();
            });
            view.note(
                "Blends from the effective grass colour towards a second colour. Grass-tinted plants follow; leaves and leaf litter do not. Apply & Reopen to preview.");
            view.row("Variation colour: " + variation.colour(), () -> {
                if (session.save()) {
                    view.remember();
                    view.openColourPicker("Grass variation", variation.colour(), value -> {
                        grassVariation(target, v -> v.colour(value));
                        session.save();
                    });
                }
            });
            String[] labels = {"Variation strength", "Patch size", "Patch balance"};
            String[] help = {"Maximum blend towards the variation colour. Zero preserves the base colour.", "Noise scale in blocks: larger values produce broader patches.", "0 favours the base colour, 1 favours the variation colour. Not an exact area percentage."};
            double[] min = {0, 4, 0}, max = {1, 512, 1};
            for (int n = 0; n < 3; n++) {
                int index = n;
                view.number(labels[n], variation.value(n), min[n], max[n], help[n],
                    value -> grassVariation(target, v -> v.with(index, value)),
                    value -> {
                        if (index == 1) {
                            return Integer.toString((int) Math.round(value));
                        }

                        return String.format(Locale.ROOT, "%.2f", value);
                    }, () -> grassVariation(target,
                        v -> v.with(index, GrassVariation.defaults().value(index))));
            }

            view.row("Reset grass variation", () -> {
                grassVariation(target, v -> GrassVariation.defaults());
                view.rebuildEditor();
            });
        }

        view.row(global ? "Restore global defaults" : "Clear overrides in this scope", () -> {
            var current = session.draft().colours();
            for (var field : BiomeColourSettings.Field.values()) {
                current = current.with(target, field, global ? BiomeColourSettings.defaults().own(null, field) : null);
            }

            if (!defaults) {
                current = current.grassVariation(current.grassVariation().with(target, null));
            }

            session.edit(session.draft().withColours(current));
            view.rebuildEditor();
        });
    }

    private void nextColourNamespace() {

        var namespaces = new TreeSet<String>();
        for (String id : view.availableBiomeIds()) {
            namespaces.add(BiomeIds.canonical(id).split(":", 2)[0]);
        }

        var scopes = new ArrayList<String>();
        scopes.add(null);
        scopes.addAll(namespaces);
        colourNamespace = scopes.get((scopes.indexOf(colourNamespace) + 1) % scopes.size());
        view.rebuildEditor();
    }

    private void cycleColourMode(String target, BiomeColourSettings.Field field) {

        var mode = session.draft().colours().mode(target, field);
        String next;
        if (mode == BiomeColourSettings.Mode.INHERIT) {
            next = BiomeColourSettings.Mode.NATIVE.name();
        }
        else if (mode == BiomeColourSettings.Mode.NATIVE) {
            next = BiomeColourSettings.Mode.GLOBAL.name();
        }
        else if (mode == BiomeColourSettings.Mode.GLOBAL && field == BiomeColourSettings.Field.WATER) {
            next = BiomeColourSettings.Mode.STANDARD_WATER.name();
        }
        else {
            next = null;
        }

        setColour(target, field, next);
        view.rebuildEditor();
    }

    private void grassVariation(String biome, UnaryOperator<GrassVariation> update) {

        var colours = session.draft().colours();
        session.edit(session.draft().withColours(colours.grassVariation(
            colours.grassVariation().with(biome, update.apply(colours.grassVariation().get(biome))))));
    }

}
