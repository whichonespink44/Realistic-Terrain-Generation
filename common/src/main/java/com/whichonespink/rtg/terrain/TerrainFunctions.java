package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Builds the named density functions needed by the selected terrain mode.
 *
 * <p>Each build starts with fresh definitions from {@link TerrainResources}, then applies the supplied
 * {@link GenerationSettings}. Custom terrain installs its base functions and optional profiles before
 * {@link TerrainBuilder} assembles the complete landscape. When mountain caves are enabled, their
 * functions are added through {@link MountainCaves} after the terrain functions are in place.
 *
 * <p>The result is a map of resource paths to JSON definitions. {@link TerrainCompilation} uses it to
 * create runtime density functions, and Workbench can write the same definitions into a data pack.
 * {@link TerrainSettingsBuilder} supplies the generator settings that refer to these functions, so both
 * must be built from the same generation settings.
 *
 * <p>The order of the transformations matters. Later steps use or replace functions installed earlier,
 * and some branches preserve separate climate functions so terrain shaping doesn't also move biome choices.
 */
public final class TerrainFunctions {

    private TerrainFunctions() {

    }

    public static Map<String, JsonElement> build(GenerationSettings tuning) throws IOException {

        var result = new LinkedHashMap<String, JsonElement>();

        installCustomTerrain(result, tuning);
        TerrainBuilder.install(result, tuning);
        if (MountainCaves.enabled()) {
            var density = TerrainSettingsBuilder.build(tuning).getAsJsonObject("noise_router").getAsJsonObject("final_density")
                .get("when_out_of_range");
            MountainCaves.install(result, density.getAsJsonObject().get("argument1"));
        }

        return result;
    }

    private static void installCustomTerrain(Map<String, JsonElement> result, GenerationSettings tuning) throws IOException {

        for (var name : TerrainResources.json("base/functions").getAsJsonArray()) {
            result.put("base/" + name.getAsString(), TerrainResources.json("base/" + name.getAsString()));
        }

        profiles(result, tuning);
    }

    private static void profiles(Map<String, JsonElement> result, GenerationSettings tuning) {

        var p = tuning.profile();
        var signal = new JsonObject();
        signal.addProperty("type", "minecraft:shifted_noise");
        signal.addProperty("noise", "minecraft:erosion");
        signal.addProperty("xz_scale", p.scale());
        signal.addProperty("y_scale", 0);
        signal.addProperty("shift_x", "rtg:terrain/base/shift_x");
        signal.addProperty("shift_y", 0);
        signal.addProperty("shift_z", "rtg:terrain/base/shift_z");
        result.put("complete/region", signal);
    }

    private static JsonElement number(double n) {

        return new JsonPrimitive(n);
    }

    private static JsonObject binaryOperation(String type, JsonElement left, JsonElement right) {

        var result = new JsonObject();
        result.addProperty("type", "minecraft:" + type);
        result.add("argument1", left);
        result.add("argument2", right);
        return result;
    }

    private static JsonElement blend(JsonElement original, JsonElement target, JsonElement weight) {

        return binaryOperation("add",
            binaryOperation("mul", binaryOperation("add", number(1), binaryOperation("mul", number(-1), weight)),
                original), binaryOperation("mul", weight, target));
    }
}
