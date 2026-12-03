package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;


/**
 * Assembles the cave functions used inside RTG's mountains while keeping cave entrances away from
 * the exposed terrain boundary.
 *
 * <p>{@link TerrainFunctions} calls this after building the complete terrain functions. It keeps the
 * native chamber shapes and extracts connecting 3D spaghetti tunnels from the bundled entrance graph.
 * Entrance noise and low-elevation 2D passages aren't carried into that upper cave branch.
 *
 * <p>The resulting graph uses the protected-cave density function to limit caves according to terrain
 * density and nominal cover. {@link TerrainSettingsBuilder} selects this branch above the lower cave
 * range and keeps the lower cave graph separate. This class assembles JSON definitions. It doesn't
 * inspect generated chunks, place blocks or change carver settings.
 *
 * <p>The extraction depends on the structure of the bundled cave JSON. Changes to that baseline need a
 * review of these transformations. The {@code rtg.disableMountainCaves} system property is a generation comparison
 * switch, so changing it changes terrain rather than just the cost of generating it.
 */
public final class MountainCaves {

    private MountainCaves() {

    }

    public static boolean enabled() {

        // Restart-only comparison switch. This changes generation, not just performance.
        return !Boolean.getBoolean("rtg.disableMountainCaves");
    }

    public static void install(Map<String, JsonElement> functions, JsonElement caves) throws IOException {

        // The frozen entrance graph bundles 3D spaghetti with entrance noise. Retain only the tunnels.
        var entrances = TerrainResources.read("base/caves/entrances");
        var spaghetti = entrances.getAsJsonObject("argument1").getAsJsonObject("argument").get("argument2");
        functions.put("complete/caves/spaghetti", spaghetti.deepCopy());
        functions.put("complete/caves/protected", protect(caves));
    }

    private static JsonElement protect(JsonElement value) {

        if (!value.isJsonObject()) {
            return value.deepCopy();
        }

        var object = value.getAsJsonObject();
        if (object.has("type") && object.get("type").getAsString().equals("minecraft:range_choice")
            && object.has("input") && object.get("input").toString().contains("rtg:terrain/base/sloped_cheese")) {

            // Replace the chamber decision before native fades, interpolation and squeeze.
            var protectedDensity = new JsonObject();
            protectedDensity.addProperty("type", "rtg:protected_caves");
            protectedDensity.add("terrain", object.get("input").deepCopy());
            protectedDensity.addProperty("depth", "rtg:terrain/base/depth");
            protectedDensity.add("chambers", interior(object.get("when_out_of_range")));
            return protectedDensity;
        }

        var result = new JsonObject();
        for (var entry : object.entrySet()) {
            result.add(entry.getKey(), protect(entry.getValue()));
        }

        return result;
    }

    private static JsonElement interior(JsonElement value) {

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
            && value.getAsString().endsWith("/caves/entrances")) {
            return new JsonPrimitive("rtg:terrain/complete/caves/spaghetti");
        }

        if (value.isJsonObject()) {
            var object = value.getAsJsonObject();
            if (object.has("type") && object.get("type").getAsString().equals("minecraft:min")
                && lowPassage(object.get("argument2"))) {

                // Keep low-elevation 2D spaghetti out of the upper graph. 3D tunnels share the chamber guard.
                return interior(object.get("argument1"));
            }

            var result = new JsonObject();
            for (var entry : value.getAsJsonObject().entrySet()) {
                result.add(entry.getKey(), interior(entry.getValue()));
            }

            return result;
        }

        return value.deepCopy();
    }

    private static boolean lowPassage(JsonElement value) {

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String name = value.getAsString();
            return name.endsWith("/caves/spaghetti_2d")
                || name.endsWith("/caves/spaghetti_roughness_function");
        }

        if (value.isJsonObject()) {
            for (var entry : value.getAsJsonObject().entrySet()) {
                if (lowPassage(entry.getValue())) {
                    return true;
                }
            }
        }

        return false;
    }

}
