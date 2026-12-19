package com.whichonespink.rtg.workbench.editor.surface;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;
import com.whichonespink.rtg.surface.SurfaceBook.Rule;
import com.whichonespink.rtg.surface.SurfaceOverride;
import com.whichonespink.rtg.surface.TerrestrialSurface;

enum SurfaceCopy {

    ALL("Whole terrestrial surface"), BASE("Top and filler"), UNDERWATER("Underwater reach"), MIXES("Surface mixes"),
    COVER("Slope cover"), STRATA("Strata"), ROCK("Rock shading and mixes"), ROCK_MIXES("Rock mixes"), SNOW(
        "Snow cover"),
    INITIAL_SNOW("Initial snowfall");

    final String label;

    SurfaceCopy(String label) {

        this.label = label;
    }

    boolean collection() {

        return this == MIXES || this == ROCK_MIXES;
    }

    List<Rule> entries(Treatment treatment) {

        return this == MIXES ? treatment.mixes() : treatment.features().treatment().rock().mixes();
    }

    private boolean includes(String field) {

        return switch (this) {
            case ALL -> true;
            case BASE -> field.startsWith("base.");
            case UNDERWATER -> field.startsWith("features.treatment.underwater.");
            case MIXES -> field.equals("mixes");
            case COVER -> field.startsWith("features.cover.");
            case STRATA -> field.equals("features.strata");
            case ROCK -> field.startsWith("features.treatment.rock");
            case ROCK_MIXES -> field.equals("features.treatment.rock.mixes");
            case SNOW -> field.startsWith("features.treatment.snow.");
            case INITIAL_SNOW -> field.startsWith("initialSnow.");
        };
    }

    SurfaceOverride changes(Treatment from, SurfaceOverride custom, Treatment to, List<Rule> selected, boolean append) {

        var changes = new TreeMap<String, SurfaceOverride.Choice>();
        for (var entry : SurfaceOverride.values(from).entrySet()) {
            String key = entry.getKey();
            if (custom != null) {
                var saved = custom.settings().get(key);
                if (custom.paused() || saved == null || !saved.active()) {
                    continue;
                }
            }

            if (includes(key)) {
                changes.put(key, new SurfaceOverride.Choice(true, entry.getValue()));
            }
        }

        var result = new SurfaceOverride(changes);
        for (var list : List.of(MIXES, ROCK_MIXES)) {
            String key = list == MIXES ? "mixes" : "features.treatment.rock.mixes";
            if (changes.containsKey(key)) {
                var rules = new ArrayList<Rule>();
                if (append) {
                    rules.addAll(list.entries(to));
                }

                rules.addAll(TerrestrialSurface.copies(collection() ? selected : list.entries(from)));
                result = result.with(key, rules);
            }
        }

        return result;
    }
}
