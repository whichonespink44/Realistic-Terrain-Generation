package com.whichonespink.rtg.terrain;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Checks the current surface changes before comparing with the historical generator hashes.
 */
public final class SurfaceGraphBaseline {

    private static final JsonArray GLOBAL_ROCK_BIOMES = JsonParser.parseString("""
        ["minecraft:snowy_slopes"]
        """).getAsJsonArray();

    private int guarded;
    private int solidSnow;

    static JsonObject restore(JsonObject settings, int expectedMaterials) {

        var baseline = new SurfaceGraphBaseline();
        var copy = settings.deepCopy();
        restoreRockSelectors(copy.get("surface_rule"));
        baseline.visit(copy.getAsJsonObject("surface_rule"), false, false);
        if (baseline.guarded != expectedMaterials || baseline.solidSnow != 1) {
            throw new AssertionError("Unexpected guarded materials or solid Grove snow rules: "
                + baseline.guarded + "/" + baseline.solidSnow);
        }

        return copy;
    }

    public static void restoreRockSelectors(JsonElement tree) {

        var rule = tree.getAsJsonObject();

        if (rule.has("sequence")) {
            for (var child : rule.getAsJsonArray("sequence")) {
                restoreRockSelectors(child);
            }
        }
        else if (rule.has("if_true")) {
            restoreMountainBiomes(rule.getAsJsonObject("if_true"));
            restoreRockSelectors(rule.get("then_run"));
        }
    }

    private static void restoreMountainBiomes(JsonObject condition) {

        var biomes = condition.get("biome_is");
        if (GLOBAL_ROCK_BIOMES.equals(biomes)) {
            var ids = new JsonArray();
            condition.add("biome_is", ids);
            ids.add("minecraft:stony_peaks");
            ids.add("minecraft:jagged_peaks");
            ids.add("minecraft:frozen_peaks");
            ids.add("minecraft:snowy_slopes");
            ids.add("minecraft:windswept_hills");
            ids.add("minecraft:windswept_gravelly_hills");
            ids.add("minecraft:windswept_forest");
        }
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
        else if (grove && powder && rule.has("result_state")) {
            var state = rule.getAsJsonObject("result_state");
            if (!state.get("Name").getAsString().equals("minecraft:snow_block")) {
                throw new AssertionError("Grove powder snow must have a solid surface");
            }

            // The current terrain fingerprints already include solid Grove snow.
            solidSnow++;
        }
    }
}
