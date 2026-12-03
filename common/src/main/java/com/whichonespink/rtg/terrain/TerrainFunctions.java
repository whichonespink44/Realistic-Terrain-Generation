package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
        for (var entry : TerrainResources.json("functions").getAsJsonArray()) {
            String name = entry.getAsString();
            result.put(name, TerrainResources.json("terrain/" + name));
        }

        if (tuning.customTerrain()) {
            installCustomTerrain(result, tuning);
            if (tuning.complete()) {
                TerrainBuilder.install(result, tuning);
                if (MountainCaves.enabled()) {
                    var density = TerrainSettingsBuilder.build(tuning).getAsJsonObject("noise_router").getAsJsonObject("final_density")
                        .get("when_out_of_range");
                    MountainCaves.install(result, density.getAsJsonObject().get("argument1"));
                }
            }

            return result;
        }

        transform(result, "overworld/offset", "add", tuning.elevation(), 0);
        transform(result, "overworld/factor", "mul", tuning.factor(), 1);
        transform(result, "overworld/jaggedness", "mul", tuning.jaggedness(), 1);
        var hills = tuning.hills();
        if (hills.strength() > 0) {

            // Freeze the climate depth separately: terrain shaping must not move vanilla biome choices.
            result.put("experiment/climate_offset", result.get("overworld/offset").deepCopy());
            result.put("experiment/climate_depth", JsonParser.parseString(
                result.get("overworld/depth").toString().replace("rtg:terrain/overworld/offset",
                    "rtg:terrain/experiment/climate_offset")));
            result.put("experiment/inland_weight", weight(hills));
            JsonElement element = new JsonPrimitive("rtg:terrain/experiment/inland_weight");
            var noise = new JsonObject();
            noise.addProperty("type", "minecraft:noise");
            noise.addProperty("noise", "minecraft:erosion");
            noise.addProperty("xz_scale", 2 / hills.scale());
            noise.addProperty("y_scale", 0);
            var target = binaryOperation("add", number((hills.height() - 128) / 128),
                binaryOperation("mul", number(hills.relief() / 128), noise));
            result.put("overworld/offset", blend(result.get("overworld/offset"), target, element));
            result.put("overworld/factor", blend(result.get("overworld/factor"), number(5), element));
            if (hills.coastElevation() > 0) {

                // A bounded coastal band, independent of the fine-detail mask. Both ends have
                // zero derivative. Fully inland and oceanic offsets retain their previous value.
                JsonElement rise = ramp(-.12, hills.inlandFull(), 1);
                JsonElement fade = binaryOperation("add", number(1),
                    binaryOperation("mul", number(-1), ramp(0, hills.inlandFull(), 1)));
                result.put("experiment/coastal_elevation_weight",
                    binaryOperation("mul", ramp(-.12, -.02, hills.strength() * hills.coastElevation()), fade));
                JsonElement coastWeight = new JsonPrimitive("rtg:terrain/experiment/coastal_elevation_weight");

                // Nominal 60-block shore shelf rises toward the inland hill field. Broad hill
                // relief grows with the rise. Native density noise still shapes the final surface.
                JsonElement coastTarget = binaryOperation("add", number((60.0 - 128) / 128),
                    binaryOperation("mul", rise,
                        binaryOperation("add", number((hills.height() - 60) / 128),
                            binaryOperation("mul", number(hills.relief() / 128), noise.deepCopy()))));
                result.put("overworld/offset", blend(result.get("overworld/offset"), coastTarget, coastWeight));
            }

            JsonElement detailWeight = element;
            if (hills.coastSmoothing() > 0) {

                // Independent detail mask: leave oceanic values alone. Smooth coastal land sooner.
                // Zero endpoint derivatives preserve a continuous transition. Full inland stays identical.
                result.put("experiment/coastal_detail", ramp(-.12, .05, hills.strength() * hills.coastSmoothing()));
                JsonElement coast = new JsonPrimitive("rtg:terrain/experiment/coastal_detail");
                detailWeight = binaryOperation("add", element, binaryOperation("mul",
                    binaryOperation("add", number(1), binaryOperation("mul", number(-1), element)), coast));
            }

            result.put("overworld/jaggedness", blend(result.get("overworld/jaggedness"), number(0), detailWeight));

            // Retain a little native fine shape. Suppress short, steep contour noise inland.
            result.put("overworld/base_3d_noise", binaryOperation("mul", result.get("overworld/base_3d_noise"),
                binaryOperation("add", number(1), binaryOperation("mul", number(-.85), detailWeight))));
        }

        return result;
    }

    private static void installCustomTerrain(Map<String, JsonElement> result, GenerationSettings tuning) throws IOException {

        for (var name : TerrainResources.json("base/functions").getAsJsonArray()) {
            result.put("base/" + name.getAsString(), TerrainResources.json("base/" + name.getAsString()));
        }

        var a = tuning.coast();
        result.put("experiment/base_land_weight", ramp(a.oceanAt(), a.landAt(), 1));
        JsonElement element = new JsonPrimitive("rtg:terrain/experiment/base_land_weight");
        if (tuning.profiles()) {
            profiles(result, tuning);
        }

        JsonElement ocean = binaryOperation("add", number((a.oceanFloor() - 128) / 128),
            binaryOperation("mul", number((a.shelfHeight() - a.oceanFloor()) / 128), ramp(-.65, a.oceanAt(), 1)));
        result.put("overworld/offset", blend(ocean, new JsonPrimitive("rtg:terrain/base/offset"), element));
        result.put("overworld/factor", blend(number(6), new JsonPrimitive("rtg:terrain/base/factor"), element));
        result.put("overworld/jaggedness",
            binaryOperation("mul", element, new JsonPrimitive("rtg:terrain/base/jaggedness")));

        // Keep biome climate on its original vanilla depth even though physical land is different.
        result.put("experiment/base_climate_offset", TerrainResources.json("terrain/overworld/offset"));
        result.put("experiment/base_climate_depth", JsonParser.parseString(
            TerrainResources.json("terrain/overworld/depth").toString().replace("rtg:terrain/overworld/offset",
                "rtg:terrain/experiment/base_climate_offset")));
        transform(result, "overworld/offset", "add", tuning.elevation(), 0);
        transform(result, "overworld/factor", "mul", tuning.factor(), 1);
        transform(result, "overworld/jaggedness", "mul", tuning.jaggedness(), 1);
    }

    private static void profiles(Map<String, JsonElement> result, GenerationSettings tuning) {

        var p = tuning.profile();
        var signal = new JsonObject();
        signal.addProperty("type", "minecraft:shifted_noise");
        signal.addProperty("noise", "minecraft:erosion");
        signal.addProperty("xz_scale", p.scale());
        signal.addProperty("y_scale", 0);
        signal.addProperty("shift_x", "minecraft:shift_x");
        signal.addProperty("shift_y", 0);
        signal.addProperty("shift_z", "minecraft:shift_z");
        result.put("experiment/profile_signal", signal);
        JsonElement low = signalRamp(ProfileSignals.LOW_START, ProfileSignals.LOW_FULL,
            "rtg:terrain/experiment/profile_signal");
        JsonElement mountain = binaryOperation("add", number(1), binaryOperation("mul", number(-1),
            signalRamp(ProfileSignals.MOUNTAIN_FULL, ProfileSignals.MOUNTAIN_START,
                "rtg:terrain/experiment/profile_signal")));
        result.put("experiment/plains_weight", low);
        result.put("experiment/mountain_weight", mountain);
        low = new JsonPrimitive("rtg:terrain/experiment/plains_weight");
        mountain = new JsonPrimitive("rtg:terrain/experiment/mountain_weight");
        JsonElement plains = binaryOperation("add", number((p.plainsHeight() - 128) / 128),
            binaryOperation("mul", number(p.plainsRelief() / 128), new JsonPrimitive("rtg:terrain/base/ridges")));
        JsonElement peaks = binaryOperation("add", number((p.mountainHeight() + p.mountainRelief() * .5 - 128) / 128),
            binaryOperation("mul", number(p.mountainRelief() * .5 / 128),
                new JsonPrimitive("rtg:terrain/base/ridges_folded")));
        result.put("base/offset", blend(blend(result.get("base/offset"), plains, low), peaks, mountain));
        result.put("base/factor", blend(blend(result.get("base/factor"), number(6), low), number(5), mountain));
        result.put("base/jaggedness", blend(blend(result.get("base/jaggedness"), number(0), low), number(.2), mountain));
        result.put("base/roughness", blend(result.get("base/roughness"),
            blend(blend(result.get("base/roughness"), number(.07), low), number(.55), mountain),
            new JsonPrimitive("rtg:terrain/experiment/base_land_weight")));
    }

    private static JsonElement signalRamp(double start, double end, String signal) {

        var ramp = ramp(start, end, 1);
        ramp.getAsJsonObject("argument").getAsJsonObject("spline").addProperty("coordinate", signal);
        return ramp;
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

    private static JsonObject weight(GenerationSettings.Hills hills) {

        return ramp(0, hills.inlandFull(), hills.strength());
    }

    private static JsonObject ramp(double start, double end, double strength) {

        var points = new JsonArray();
        for (int i = 0; i < 2; i++) {
            var point = new JsonObject();
            point.addProperty("location", i == 0 ? start : end);
            point.addProperty("value", i * strength);
            point.addProperty("derivative", 0);
            points.add(point);
        }

        var spline = new JsonObject();
        spline.addProperty("coordinate", "rtg:terrain/overworld/continents");
        spline.add("points", points);
        var function = new JsonObject();
        function.addProperty("type", "minecraft:spline");
        function.add("spline", spline);
        var cached = new JsonObject();
        cached.addProperty("type", "minecraft:flat_cache");
        cached.add("argument", function);
        return cached;
    }

    private static void transform(Map<String, JsonElement> result, String name, String operator, double amount,
                                  double identity) {

        if (amount == identity) {
            return;
        }

        var wrap = new JsonObject();
        wrap.addProperty("type", "minecraft:" + operator);
        wrap.add("argument1", result.get(name));
        wrap.addProperty("argument2", amount);
        result.put(name, wrap);
    }
}
