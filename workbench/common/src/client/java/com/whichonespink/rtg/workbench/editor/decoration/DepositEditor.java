package com.whichonespink.rtg.workbench.editor.decoration;

import java.util.Locale;
import java.util.TreeSet;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits per-biome limits for inherited ore features.
 *
 * <p>The feature list combines live ore features with default and saved limits, so existing edits
 * remain accessible. Updates replace the selected feature's limit in the current biome recipe.</p>
 *
 * <p>These limits restrict native ore placement. They don't create deposits or increase the
 * frequency or height range defined by the original feature.</p>
 */
public final class DepositEditor {

    private String depositFeature;

    public void resetNavigation() {

        depositFeature = null;
    }

    private String query = "";
    private final WorkbenchEditingSession session;

    private void filter(String value) {

        query = value;
    }

    private boolean matches(String id) {

        return id.contains(query.strip().toLowerCase(Locale.ROOT).replace(' ', '_'));
    }

    private final NativeDecorationEditorView view;

    public DepositEditor(WorkbenchEditingSession session, NativeDecorationEditorView view) {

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

        view.heading("Ore / stone deposit limits");
        view.note("Per-biome restrictions on native ore features. Unlisted features inherit normal generation.");
        view.note("Limits clip individual blocks; they do not increase native height ranges or frequency.");
        view.note(
            "RTG globally caps dirt, gravel, granite, diorite and andesite deposits at Y60, regardless of overrides.");
        view.note("Ocean variants additionally disable these deposits at all heights by default.");
        view.note("Vanilla ore placement and mods using it are supported. Custom generators may bypass these limits.");
        if (depositFeature != null) {
            String id = depositFeature;
            var limit = OreDeposits.limit(session.draft().decorations(), biomeKey(), id);
            view.heading(id);
            view.row(limit.enabled() ? "Enabled" : "Disabled", () -> {
                var v = OreDeposits.limit(session.draft().decorations(), biomeKey(), id);
                recipe(recipe().deposit(id, new OreDeposits.Limit(!v.enabled(), v.minY(), v.maxY())));
                view.rebuildEditor();
            });
            depositHeight(id, true, limit.minY());
            depositHeight(id, false, limit.maxY());
            view.row("Clear local restriction (global cap remains)", () -> {
                recipe(recipe().deposit(id, OreDeposits.UNRESTRICTED));
                view.rebuildEditor();
            });
            view.row("Restore inherited limit", () -> {
                recipe(recipe().deposit(id, null));
                view.rebuildEditor();
            });
            view.row("< All deposits", () -> {
                depositFeature = null;
                view.rebuildEditor();
            });
            return;
        }

        var ids = new TreeSet<String>();
        for (var feature : view.nativeFeatures()) {
            if (feature.ore() && feature.id() != null) {
                ids.add(feature.id());
            }
        }

        ids.addAll(OreDeposits.defaults(biomeKey()).keySet());
        ids.addAll(recipe().depositLimits().keySet());
        view.filter(query, "Filter deposits by name or mod ID", this::filter);
        for (String id : ids) {
            if (!matches(id)) {
                continue;
            }

            var limit = OreDeposits.limit(session.draft().decorations(), biomeKey(), id);
            view.row(id + " [" + (limit.enabled() ? limit.minY() + " to " + limit.maxY() : "OFF") + "]", () -> {
                depositFeature = id;
                view.rebuildEditor();
            });
        }

        if (ids.isEmpty()) {
            view.note("No native ore features registered for this biome.");
        }
    }

    private void depositHeight(String id, boolean minimum, int value) {

        view.depositHeight(minimum, value, text -> {
            int next = Integer.parseInt(text.trim());
            var current = OreDeposits.limit(session.draft().decorations(), biomeKey(), id);
            var limit = new OreDeposits.Limit(current.enabled(), minimum ? next : current.minY(),
                minimum ? current.maxY() : next);
            recipe(recipe().deposit(id, limit));
            session.error("");
            view.rebuildEditor();
        });
    }
}
