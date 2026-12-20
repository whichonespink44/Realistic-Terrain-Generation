package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.Locale;
import java.util.TreeMap;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.nativefeature.VanillaDecorationBaseline;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits which inherited vanilla features a biome recipe allows.
 *
 * <p>Controls combine eligible live features with saved overrides and the frozen vanilla baseline.
 * They update recipe suppression policy rather than altering feature definitions or unregistering
 * features. Bulk choices and individual overrides share the same draft recipe.</p>
 */
public final class InheritedDecorationEditor {

    private String query = "";
    private final WorkbenchEditingSession session;

    private void filter(String value) {

        query = value;
    }

    private boolean matches(String id) {

        return id.contains(query.strip().toLowerCase(Locale.ROOT).replace(' ', '_'));
    }

    private final NativeDecorationEditorView view;

    public InheritedDecorationEditor(WorkbenchEditingSession session, NativeDecorationEditorView view) {

        this.session = session;
        this.view = view;
    }

    private String biomeKey() {

        return BiomeIds.canonical(view.selectedBiome());
    }

    private BiomeRecipe recipe() {

        return session.draft().decorations().recipe(biomeKey());
    }

    private void recipe(BiomeRecipe value) {

        session.edit(session.draft().withDecorations(session.draft().decorations().with(biomeKey(), value)));
    }

    public void build() {

        view.heading("Inherited surface decorations");
        view.note(
            "Applies only to RTG generation. Terrain, surface painting, generated structures, ores and underground stages remain unchanged.");
        view.note(
            "Includes vegetation and audited surface boulders/ice. Unknown additions are preserved by the vanilla bulk action. All features remain registered.");
        view.row("Disable vanilla surface decorations", () -> {
            recipe(recipe().mode(true, false));
            view.rebuildEditor();
        });
        view.row("Restore inherited decorations", () -> {
            recipe(recipe().mode(false, false));
            view.rebuildEditor();
        });
        view.row("TEST: Disable all listed decorations (including mods)", () -> {
            recipe(recipe().mode(false, true));
            view.rebuildEditor();
        });
        view.filter(query, "Filter features by name or mod ID", this::filter);
        var structures = BiomeRecipe.surfaceStructures(biomeKey());
        if (!structures.isEmpty()) {
            view.heading("Surface formations");
            view.note("Independent on/off controls. The bulk decoration buttons above leave these unchanged.");
            for (String id : structures) {
                if (!matches(id)) {
                    continue;
                }

                boolean on = recipe().allows(biomeKey(), id, 4);
                view.row((on ? "[ON] " : "[OFF] ") + id, new Runnable() {

                    @Override
                    public void run() {

                        recipe(recipe().toggle(id, !on));
                        view.rebuildEditor();
                    }
                });
            }

            view.heading("Other inherited decorations");
        }

        var features = new TreeMap<String, Integer>();
        var liveFeatures = view.nativeFeatures();
        for (int step : new int[]{2, 9}) {
            for (var feature : liveFeatures) {
                String id = feature.id();
                if (feature.stage() == step && id != null && (step == 9 || VanillaDecorationBaseline.contains(
                    biomeKey(), id))) {
                    features.put(id, step);
                }
            }
        }

        for (var id : recipe().overrides().keySet()) {
            if (!BiomeRecipe.surfaceStructure(id)) {
                features.putIfAbsent(id, 9);
            }
        }

        for (var e : features.entrySet()) {
            String id = e.getKey();
            if (!matches(id)) {
                continue;
            }

            boolean on = recipe().allows(biomeKey(), id, e.getValue());
            view.row((on ? "[ON] " : "[OFF] ") + id, () -> {
                recipe(recipe().toggle(id, !on));
                view.rebuildEditor();
            });
        }

        if (features.isEmpty() && structures.isEmpty()) {
            view.note("No supported surface features registered for this biome.");
        }

        view.note(
            "ON means eligible to run, not guaranteed to find a valid position. A mod that modifies a suppressed vanilla feature is suppressed with it.");
    }

}
