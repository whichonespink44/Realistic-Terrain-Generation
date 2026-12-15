package com.whichonespink.rtg.surface.rule;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Keeps native Grove powder-snow patches solid; brushes place collectible deposits separately.
 */
public final class GrovePowderSnowRules {

    public static void apply(JsonObject rule) {

        visit(rule, false);
    }

    private static void visit(JsonObject rule, boolean grove) {

        if (rule.has("sequence")) {
            for (JsonElement child : rule.getAsJsonArray("sequence")) {
                visit(child.getAsJsonObject(), grove);
            }
        }
        else if (rule.has("if_true")) {
            JsonObject condition = rule.getAsJsonObject("if_true");
            if (condition.has("biome_is")) {
                JsonElement biomes = condition.get("biome_is");
                grove = biomes.isJsonPrimitive() && biomes.getAsString().equals("minecraft:grove");
                if (biomes.isJsonArray()) {
                    grove = biomes.getAsJsonArray().size() == 1
                        && biomes.getAsJsonArray().get(0).getAsString().equals("minecraft:grove");
                }
            }

            visit(rule.getAsJsonObject("then_run"), grove);
        }
        else if (grove && rule.has("result_state")) {
            JsonObject state = rule.getAsJsonObject("result_state");
            if (state.get("Name").getAsString().equals("minecraft:powder_snow")) {
                state.addProperty("Name", "minecraft:snow_block");
            }
        }
    }

    private GrovePowderSnowRules() {

    }
}
