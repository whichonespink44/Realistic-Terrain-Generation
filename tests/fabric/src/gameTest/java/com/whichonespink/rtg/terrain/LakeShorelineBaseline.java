package com.whichonespink.rtg.terrain;

import java.util.Map;

import com.google.gson.JsonElement;

/**
 * Keeps historical terrain fingerprints independent of shoreline authoring.
 */
public final class LakeShorelineBaseline {

    private LakeShorelineBaseline() {

    }

    public static void restore(Map<String, JsonElement> functions) {

        if (!functions.containsKey("complete/lake_detail")) {
            return;
        }

        restoreAbundance(functions);

        functions.get("complete/lake_detail").getAsJsonObject().addProperty("scale", 110);
        functions.get("complete/lake_noise").getAsJsonObject().getAsJsonObject("argument1")
            .getAsJsonObject("argument2").addProperty("argument1", .075);
    }

    public static void restoreAbundance(Map<String, JsonElement> functions) {

        if (!functions.containsKey("complete/lake_noise")) {
            return;
        }

        var regionalPenalty = functions.get("complete/lake_noise").getAsJsonObject().getAsJsonObject("argument2")
            .getAsJsonObject("argument2").getAsJsonObject("argument2");
        var region = regionalPenalty.getAsJsonObject("argument2");
        if ("minecraft:max".equals(region.get("type").getAsString())) {
            regionalPenalty.add("argument2", region.get("argument1").deepCopy());
        }
    }
}
