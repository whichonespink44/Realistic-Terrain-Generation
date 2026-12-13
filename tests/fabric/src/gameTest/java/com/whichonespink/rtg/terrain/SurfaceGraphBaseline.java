package com.whichonespink.rtg.terrain;

import com.google.gson.JsonObject;

/**
 * Checks the current surface changes before comparing with the historical generator hashes.
 */
final class SurfaceGraphBaseline {

    private final boolean complete;
    private int guarded;
    private int solidSnow;

    private SurfaceGraphBaseline(boolean complete) {

        this.complete = complete;
    }

    static JsonObject restore(JsonObject settings, boolean complete, int expectedMaterials) {

        var baseline = new SurfaceGraphBaseline(complete);
        var copy = settings.deepCopy();
        baseline.visit(copy.getAsJsonObject("surface_rule"), false, false);
        int expectedSnow = complete ? 1 : 0;
        if (baseline.guarded != expectedMaterials || baseline.solidSnow != expectedSnow) {
            throw new AssertionError("Unexpected guarded materials or solid Grove snow rules: "
                + baseline.guarded + "/" + baseline.solidSnow);
        }

        return copy;
    }

    private void visit(JsonObject rule, boolean grove, boolean powder) {

        if (rule.has("sequence")) {
            for (var child : rule.getAsJsonArray("sequence")) {
                visit(child.getAsJsonObject(), grove, powder);
            }
        }
        else if (rule.has("if_true")) {
            var condition = rule.getAsJsonObject("if_true");
            if (condition.has("biome_is")) {
                var biomes = condition.get("biome_is");
                if (biomes.isJsonArray() && biomes.getAsJsonArray().size() == 1) {
                    biomes = biomes.getAsJsonArray().get(0);
                }

                grove = biomes.isJsonPrimitive() && biomes.getAsString().equals("minecraft:grove");
            }

            if (condition.has("noise")) {
                powder = condition.get("noise").getAsString().equals("minecraft:powder_snow");
            }

            visit(rule.getAsJsonObject("then_run"), grove, powder);
        }
        else if (rule.get("type").getAsString().equals("rtg:surface_material")) {
            String expected = guarded == 0 ? "minecraft:podzol" : "minecraft:dirt";
            if (!grove || rule.size() != 2 || !expected.equals(rule.get("block").getAsString())) {
                throw new AssertionError("Unexpected surface material fields: " + rule);
            }

            var state = new JsonObject();
            state.add("Name", rule.remove("block"));
            rule.addProperty("type", "minecraft:block");
            rule.add("result_state", state);
            guarded++;
        }
        else if (complete && grove && powder && rule.has("result_state")) {
            var state = rule.getAsJsonObject("result_state");
            if (!state.get("Name").getAsString().equals("minecraft:snow_block")) {
                throw new AssertionError("Grove powder snow must have a solid surface");
            }

            state.addProperty("Name", "minecraft:powder_snow");
            solidSnow++;
        }
    }
}
