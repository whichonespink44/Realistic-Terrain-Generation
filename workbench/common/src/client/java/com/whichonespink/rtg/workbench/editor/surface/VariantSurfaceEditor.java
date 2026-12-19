package com.whichonespink.rtg.workbench.editor.surface;

import java.util.Set;

import com.google.gson.JsonElement;

import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.workbench.editor.RegionalEditor;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;
import com.whichonespink.rtg.workbench.editor.WorkbenchSection;

final class VariantSurfaceEditor {

    private static final Set<String> COLLECTIONS = Set.of("mixes", "features.strata", "features.treatment.rock.mixes",
        "features.treatment.rock.dark", "features.treatment.snow.terrain", "initialSnow.blocks");
    private final SurfaceTarget target;
    private final WorkbenchEditingSession session;
    private final SurfaceEditorView view;
    private boolean managing;
    private String field;
    private Action pending;

    private enum Action {RESET, CLEAR}

    VariantSurfaceEditor(SurfaceTarget target, WorkbenchEditingSession session, SurfaceEditorView view) {

        this.target = target;
        this.session = session;
        this.view = view;
    }

    void reset() {

        managing = false;
        field = null;
        pending = null;
    }

    String route() {

        return target.regional() + "/" + managing + "/" + field + "/" + pending;
    }

    private void switchTarget() {

        view.remember();
        target.switchTarget();
        reset();
        view.rebuildEditor();
    }

    private void regions() {

        view.select(WorkbenchSection.REGIONS);
    }

    boolean header() {

        String name = target.selected().name();
        if (!target.regional()) {
            view.heading("Biome base");
            RegionalEditor.surfaceSummary(session, view, BiomeIds.canonical(view.selectedBiome()));
            view.row("Edit variant / " + name, this::switchTarget);
            view.row("Regional variants", this::regions);
            return true;
        }

        view.heading("Variant / " + name);
        view.row("Edit biome base", this::switchTarget);
        view.row("Regional variants", this::regions);
        var saved = target.saved();
        int collections = 0;
        int settings = 0;
        for (var entry : saved.settings().entrySet()) {
            if (entry.getValue().active()) {
                if (COLLECTIONS.contains(entry.getKey())) {
                    collections++;
                }
                else {
                    settings++;
                }
            }
        }

        if (saved.isEmpty()) {
            view.note("Inherits the biome surface. Editing a setting creates its override.");
        }
        else {
            view.row(saved.paused() ? "Customise surface" : "Inherit entire surface", this::toggleMaster);
            view.note("Selected overrides / " + settings + " settings, " + collections + " collections. "
                + (saved.settings().size() - settings - collections) + " inactive.");
        }

        view.row("Manage overrides", this::manage);
        if (saved.paused()) {
            view.note("Using the biome base. Customise surface restores the saved selection.");
            return false;
        }

        view.note("Only changed settings are overridden. Stepped snow and water policies belong to the biome base.");
        return true;
    }

    boolean editable(String key, String label) {

        if (!target.regional()) {
            return true;
        }

        var choice = target.saved().settings().get(key);
        if (choice != null && choice.active()) {
            view.row("Inherit " + label, new Toggle(key));
            return true;
        }

        view.row((choice == null ? "Override " : "Restore ") + label, new Toggle(key));
        return false;
    }

    private void toggleMaster() {

        var saved = target.saved();
        update(saved.paused(!saved.paused()));
    }

    private void manage() {

        view.remember();
        managing = true;
        view.rebuildEditor();
    }

    private void back() {

        reset();
        view.rebuildEditor();
    }

    private void list() {

        field = null;
        view.rebuildEditor();
    }

    boolean buildPage() {

        if (!managing) {
            return false;
        }

        view.heading(target.selected().name() + " / Overrides");
        var saved = target.saved();
        if (pending != null) {
            String scope = field == null ? "all saved overrides" : label(field);
            if (pending == Action.RESET) {
                view.note(
                    "Replace " + scope + " with current biome values? Active and inactive choices are preserved.");
                view.row("Confirm reset", this::confirm);
            }
            else {
                view.note("Remove " + scope + " including inactive data? This cannot be undone.");
                view.row("Confirm clear", this::confirm);
            }

            view.row("Cancel", this::cancel);
            return true;
        }

        if (saved.paused()) {
            view.note("Entire surface inherited. These selections take effect when you resume customisation.");
        }

        var base = SurfaceOverride.values(target.base());
        if (field != null) {
            view.row("< All settings", this::list);
            view.heading(label(field));
            view.note("Biome base / " + describe(base.get(field)));
            var choice = saved.settings().get(field);
            if (choice == null) {
                view.row("Override from base", new Toggle(field));
            }
            else {
                view.note((choice.active() ? "Selected / " : "Inactive / ") + describe(choice.value()));
                view.row(choice.active() ? "Inherit from base" : "Restore override", new Toggle(field));
                view.row("Reset from base", this::requestReset);
                view.row("Clear override", this::requestClear);
            }

            return true;
        }

        view.row("< Surface", this::back);
        if (!saved.isEmpty()) {
            view.row("Reset all from base", this::requestReset);
            view.row("Clear all overrides", this::requestClear);
        }

        view.note("Select a setting to compare with the base or change its inheritance.");
        for (var entry : base.entrySet()) {
            String key = entry.getKey();
            var choice = saved.settings().get(key);
            String origin = "Base";
            var value = entry.getValue();
            if (choice != null && choice.active() && !saved.paused()) {
                value = choice.value();
                origin = "Own";
            }
            else if (choice != null) {
                origin = "Base (saved)";
            }

            view.row(origin + " / " + label(key) + " / " + describe(value), new Open(key));
        }

        return true;
    }

    private static String label(String key) {

        return switch (key) {
            case "mixes" -> "Surface mixes";
            case "features.treatment.rock.dark" -> "Dark regional palette";
            case "features.treatment.snow.terrain" -> "Snow terrain conditions";
            case "initialSnow.blocks" -> "Initial snow blocks";
            case "base.depth" -> "Filler depth";
            case "features.treatment.mode" -> "Terrestrial mode";
            default -> {
                String text = key.replace("features.treatment.", "").replace("features.", "")
                    .replace('.', ' ').replaceAll("([A-Z])", " $1");
                yield Character.toUpperCase(text.charAt(0)) + text.substring(1);
            }
        };
    }

    private static String describe(JsonElement value) {

        if (value.isJsonArray()) {
            return value.getAsJsonArray().size() + " entries";
        }

        if (value.isJsonObject()) {
            var object = value.getAsJsonObject();
            if (object.has("layers")) {
                return (object.get("enabled").getAsBoolean() ? "On / " : "Off / ")
                    + object.getAsJsonArray("layers").size() + " layers";
            }

            if (object.has("distribution")) {
                return object.get("distribution").getAsString();
            }

            return object.size() + " entries";
        }

        return value.getAsString().isEmpty() ? "Inherit" : value.getAsString();
    }

    private final class Open implements Runnable {

        private final String key;

        Open(String key) {

            this.key = key;
        }

        @Override
        public void run() {

            view.remember();
            field = key;
            view.rebuildEditor();
        }
    }

    private final class Toggle implements Runnable {

        private final String key;

        Toggle(String key) {

            this.key = key;
        }

        @Override
        public void run() {

            var saved = target.saved();
            var choice = saved.settings().get(key);
            update(saved.active(key, choice == null || !choice.active(), target.base()));
        }
    }

    private void requestReset() {

        request(Action.RESET);
    }

    private void requestClear() {

        request(Action.CLEAR);
    }

    private void request(Action action) {

        view.remember();
        pending = action;
        view.rebuildEditor();
    }

    private void cancel() {

        pending = null;
        view.rebuildEditor();
    }

    private void confirm() {

        var next = target.saved();
        var keys = field == null ? next.settings().keySet() : Set.of(field);
        for (String key : keys) {
            next = pending == Action.RESET ? next.reset(key, target.base()) : next.clear(key);
        }

        pending = null;
        update(next);
    }

    private void update(SurfaceOverride value) {

        try {
            target.apply(value);
        }
        catch (RuntimeException exception) {
            session.error("These settings conflict. Check the related overrides. " + exception.getMessage());
        }

        view.rebuildEditor();
    }
}
