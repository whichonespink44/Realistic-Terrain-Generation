package com.whichonespink.rtg.workbench.editor.terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;
import com.whichonespink.rtg.workbench.editor.WorkbenchEditingSession;

/**
 * Edits shared underground river materials and lighting without changing roof geometry.
 * Picker navigation doesn't save a draft, and each edit retains unrelated world settings.
 */
public final class UndergroundRiverEditor {

    private static final String[] MATERIALS = {"Base rock", "First rock patch", "Second rock patch"};
    private static final String[] CONTROLS = {"Glowberry abundance", "Minimum vine length",
        "Maximum vine length", "Glow lichen budget"};
    private final WorkbenchEditingSession session;
    private final TerrainEditorView view;
    private int picking = -1;
    private String search = "";

    public UndergroundRiverEditor(WorkbenchEditingSession session, TerrainEditorView view) {

        this.session = session;
        this.view = view;
    }

    public String route() {

        return picking + "/" + search;
    }

    public void resetNavigation() {

        picking = -1;
        search = "";
    }

    public void build() {

        if (picking >= 0) {
            picker();
            return;
        }

        var settings = current();
        view.heading("Underground rivers");
        view.row("Enabled: " + settings.enabled(), this::toggle);
        view.note("Apply and regenerate to see changes. Roof heights remain fixed at 12-18 blocks.");
        view.note("Rock patches continue across walls and ceilings. Unsupported or falling materials are skipped.");
        for (int i = 0; i < 3; i++) {
            var choice = new MaterialControl(i);
            view.row(MATERIALS[i] + ": " + settings.palette().get(i), choice::pick);
        }

        view.note("Lighting prioritises dry footing. Lower budgets can leave dark areas and allow mobs to spawn.");
        view.note("Vine lengths are shortened where needed to preserve water and walking clearance.");
        for (int i = 0; i < CONTROLS.length; i++) {
            var control = new LightControl(i);
            int maximum = i == 0 ? 100 : 12;
            if (i == 3) {
                maximum = 64;
            }

            int minimum = i == 1 || i == 2 ? 2 : 0;
            view.number(CONTROLS[i], value(settings, i), minimum, maximum,
                "Shared by all underground rivers. Apply and regenerate to see changes.",
                control::change, control::format, control::reset);
        }

        view.row("Reset underground river authoring", this::reset);
    }

    private UndergroundRiverSettings current() {

        return session.draft().world().undergroundRivers();
    }

    private void save(UndergroundRiverSettings settings) {

        session.edit(session.draft().withWorld(session.draft().world().withUndergroundRivers(settings)));
    }

    private void toggle() {

        save(current().withEnabled(!current().enabled()));
        view.rebuildEditor();
    }

    private void reset() {

        save(UndergroundRiverSettings.defaults().withEnabled(current().enabled()));
        view.rebuildEditor();
    }

    private static double value(UndergroundRiverSettings settings, int index) {

        return switch (index) {
            case 0 -> settings.vineAbundance() * 100;
            case 1 -> settings.minimumVineLength();
            case 2 -> settings.maximumVineLength();
            default -> settings.lichenBudget();
        };
    }

    private void closePicker() {

        view.remember();
        resetNavigation();
        view.rebuildEditor();
    }

    private void searchChanged(String value) {

        search = value;
    }

    private void picker() {

        view.row("< Underground rivers", this::closePicker);
        view.heading(MATERIALS[picking]);
        view.search(search, "Search block name or mod:block_id", this::searchChanged);
        view.row("Search blocks", view::rebuildEditor);
        view.note("Default block states. Gravity, fluid, block-entity and unsupported choices aren't painted.");
        String query = search.trim().toLowerCase(Locale.ROOT);
        var ids = new ArrayList<>(BuiltInRegistries.BLOCK.keySet());
        ids.sort(Comparator.comparing(Identifier::toString));
        for (var id : ids) {
            String name = BuiltInRegistries.BLOCK.getValue(id).getName().getString();
            if (id.toString().contains(query) || name.toLowerCase(Locale.ROOT).contains(query)) {
                view.row(name + " / " + id, new BlockChoice(id.toString()));
            }
        }
    }

    private final class BlockChoice implements Runnable {

        private final String id;

        private BlockChoice(String id) {

            this.id = id;
        }

        @Override
        public void run() {

            save(current().withBlock(picking, id));
            closePicker();
        }
    }

    private final class MaterialControl {

        private final int index;

        private MaterialControl(int index) {

            this.index = index;
        }

        private void pick() {

            view.remember();
            picking = index;
            search = "";
            view.rebuildEditor();
        }
    }

    private final class LightControl {

        private final int index;

        private LightControl(int index) {

            this.index = index;
        }

        private void change(double raw) {

            var settings = current();
            int rounded = (int) Math.round(raw);
            double abundance = settings.vineAbundance();
            int minimum = settings.minimumVineLength();
            int maximum = settings.maximumVineLength();
            int budget = settings.lichenBudget();
            switch (index) {
                case 0 -> abundance = rounded / 100.0;
                case 1 -> {
                    minimum = rounded;
                    maximum = Math.max(maximum, minimum);
                }
                case 2 -> {
                    maximum = rounded;
                    minimum = Math.min(minimum, maximum);
                }
                default -> budget = rounded;
            }

            save(settings.withLighting(abundance, minimum, maximum, budget));
        }

        private String format(double number) {

            if (index == 0) {
                return Math.round(number) + "%";
            }

            return Long.toString(Math.round(number));
        }

        private void reset() {

            change(value(UndergroundRiverSettings.defaults(), index));
        }
    }
}
