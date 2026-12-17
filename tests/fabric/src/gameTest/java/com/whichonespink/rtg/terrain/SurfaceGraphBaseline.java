package com.whichonespink.rtg.terrain;

import com.google.gson.JsonObject;

/**
 * Checks the current surface changes before comparing with the historical generator hashes.
 */
public final class SurfaceGraphBaseline {

    private int nativePowder;
    private int nativeCalcite;

    static JsonObject restore(JsonObject settings) {

        var baseline = new SurfaceGraphBaseline();
        var copy = settings.deepCopy();
        baseline.visit(copy.getAsJsonObject("surface_rule"), false, false);
        if (baseline.nativePowder != 2) {
            throw new AssertionError("Expected two native Grove powder rules, found " + baseline.nativePowder);
        }

        if (baseline.nativeCalcite != 2) {
            throw new AssertionError("Expected two native calcite rules, found " + baseline.nativeCalcite);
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

            var child = rule.getAsJsonObject("then_run");
            if (condition.has("noise") && condition.get("noise").getAsString().equals("minecraft:calcite")) {
                var state = child.getAsJsonObject("result_state");
                if (state == null || !state.get("Name").getAsString().equals("minecraft:calcite")) {
                    throw new AssertionError("Native calcite proposals must remain intact");
                }

                // Only the historical fingerprint used stone at these two sites.
                state.addProperty("Name", "minecraft:stone");
                nativeCalcite++;
            }

            visit(child, grove, powder);
        }
        else if (grove && powder && rule.has("result_state")) {
            var state = rule.getAsJsonObject("result_state");
            if (!state.get("Name").getAsString().equals("minecraft:powder_snow")) {
                throw new AssertionError("Native Grove powder proposals must remain intact");
            }

            nativePowder++;
        }
    }
}
