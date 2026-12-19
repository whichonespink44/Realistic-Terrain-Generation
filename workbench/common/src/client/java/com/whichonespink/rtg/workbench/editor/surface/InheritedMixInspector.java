package com.whichonespink.rtg.workbench.editor.surface;

import java.util.Locale;

import com.whichonespink.rtg.surface.SurfaceBook.Rule;
import com.whichonespink.rtg.surface.TerrainConditions;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrestrialSurface.Options;
import com.whichonespink.rtg.surface.TerrestrialSurface.Target;

final class InheritedMixInspector {

    private final SurfaceEditorView view;

    InheritedMixInspector(SurfaceEditorView view) {

        this.view = view;
    }

    void show(Rule rule, boolean rock) {

        view.note("Read only. This mix follows the biome base.");
        view.note("Return to Surface to customise the entire list for this variant.");
        view.heading("Materials");
        view.note(rule.enabled() ? "Enabled" : "Disabled");
        var palette = rule.palette();
        if (palette == null) {
            view.note(rule.block());
        }
        else {
            view.note(rule.block() + " / weight " + palette.primaryWeight());
            for (var entry : palette.alternatives()) {
                view.note(entry.block() + " / weight " + entry.weight());
            }

            view.note("Material scale " + palette.scale() + " blocks");
        }

        var terrain = rule.conditions();
        view.heading("Distribution");
        view.note(name(terrain.distribution()));
        if (terrain.distribution() != Distribution.TERRAIN) {
            String selection = switch (rule.selection()) {
                case BELOW -> "Below " + rule.low();
                case ABOVE -> "Above " + rule.high();
                case OUTSIDE -> "Below " + rule.low() + " or above " + rule.high();
            };
            view.note(selection);
            view.note("Broad scale " + rule.scale() + " blocks");
            view.note("Detail scale " + rule.detailScale() + " blocks");
            view.note("Detail strength " + rule.detailStrength());
        }

        if (terrain.distribution() != Distribution.NOISE) {
            conditions(terrain);
        }

        view.heading("Eligible ground");
        switch (rule.target()) {
            case SELECTED ->
                view.note(rule.ground().isEmpty() ? "No eligible blocks" : String.join(", ", rule.ground()));
            case BASE -> view.note(rock ? "Base rock" : "Biome top block");
            case ANY -> view.note("Any eligible ground");
        }

        if (rock) {
            return;
        }

        var options = rule.options() == null ? Options.defaults(Target.SELECTED) : rule.options();
        view.heading("Mix filler");
        view.note(options.filler().isEmpty() ? "Inherit filler material" : options.filler());
        view.note(options.depth() < 0 ? "Inherit filler depth" : "Depth in blocks / " + options.depth());
        if (!options.eligibleFiller().isEmpty()) {
            view.note("Additional eligible blocks / " + String.join(", ", options.eligibleFiller()));
        }
    }

    private void conditions(TerrainConditions terrain) {

        view.heading("Terrain conditions");
        view.note("Influence " + terrain.influence() + " / Minimum suitability " + terrain.minimumSuitability());
        for (var entry : terrain.conditions().entrySet()) {
            var condition = entry.getValue();
            String label = name(entry.getKey());
            if (condition.relativeToSea()) {
                label += " relative to sea level";
            }

            if (condition.minimum() != null) {
                label += " / Minimum " + condition.minimum();
            }

            if (condition.maximum() != null) {
                label += " / Maximum " + condition.maximum();
            }

            view.note(label);
            var preference = condition.preference();
            if (preference != null) {
                String range = name(preference.direction()) + " / Start " + preference.start()
                    + " / Full effect " + preference.full();
                if (preference.upperFull() != null) {
                    range += " to " + preference.upperFull() + " / End " + preference.end();
                }

                view.note(range + " / Weight " + preference.weight());
            }
        }
    }

    private static String name(Enum<?> value) {

        String text = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
