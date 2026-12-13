package com.whichonespink.rtg.terrain;

import java.io.IOException;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import com.whichonespink.rtg.generation.protection.GenerationProtection;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.rock.RockSurfaceRules;
import com.whichonespink.rtg.surface.rule.BadlandsSurfaceRule;
import com.whichonespink.rtg.surface.rule.BaseSurfaceRules;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.surface.rule.GrovePowderSnowRules;
import com.whichonespink.rtg.surface.water.CoastalCliffSurfaceRule;
import com.whichonespink.rtg.surface.water.OceanSurfaceRule;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;

/**
 * Builds the noise-generator settings that connect RTG's terrain functions to Minecraft's generator.
 *
 * <p>It starts with fresh settings from {@link TerrainResources}, then adjusts the noise router, cave
 * density and surface rules for the selected terrain mode. The router tells Minecraft which functions
 * to use for terrain density and climate sampling. The surface rules decide which materials cover the
 * terrain after its shape has been generated.
 *
 * <p>{@link TerrainFunctions} builds the named functions referenced here. Both builders must use the
 * same {@link GenerationSettings} so the references and terrain mode agree. This class produces JSON
 * settings. It doesn't resolve their references or place blocks itself.
 *
 * <p>Complete terrain moves the upper density fade towards the world ceiling and separates the lower
 * cave graph from the protected mountain-cave branch. Those changes depend on the structure of the bundled
 * baseline JSON. If that baseline changes, the graph transformations here need to be checked as well.
 */
public final class TerrainSettingsBuilder {

    private TerrainSettingsBuilder() {

    }

    public static JsonObject build(GenerationSettings tuning) throws IOException {

        return build(tuning, true);
    }

    public static JsonObject build(GenerationSettings tuning, boolean protectCaveEntrances) throws IOException {

        var settings = TerrainResources.read("noise-settings");
        if (tuning.customTerrain()) {
            var router = settings.getAsJsonObject("noise_router");
            for (var entry : TerrainResources.read("base/router").entrySet()) {
                router.add(entry.getKey(), entry.getValue());
            }

            router.addProperty("depth", "rtg:terrain/experiment/base_climate_depth");
        }

        if (tuning.hills().strength() > 0 && !tuning.customTerrain()) {
            settings.getAsJsonObject("noise_router").addProperty("depth", "rtg:terrain/experiment/climate_depth");
        }

        if (tuning.profiles()) {
            var router = settings.getAsJsonObject("noise_router");
            String erosion = "rtg:terrain/experiment/profile_signal";
            if (tuning.complete()) {
                if (tuning.simplex().aridRegions()) {
                    erosion = "rtg:terrain/complete/arid_region";
                }
                else {
                    erosion = "rtg:terrain/complete/region";
                }
            }

            router.addProperty("erosion", erosion);
            router.addProperty("depth", "rtg:terrain/base/depth");
        }

        if (tuning.complete()) {
            var router = settings.getAsJsonObject("noise_router");

            // Complete terrain owns its summit heights. The inherited Y240-256 fade
            // otherwise flattens peaks long before the actual world ceiling.
            int top = settings.getAsJsonObject("noise").get("min_y").getAsInt()
                + settings.getAsJsonObject("noise").get("height").getAsInt();
            moveUpperFade(router, top - 32, top - 8);

            // Keep the lower graph intact; select the world's upper cave policy outside interpolation.
            var finalDensity = router.get("final_density").deepCopy();
            var noCaves = withoutNoiseCaves(finalDensity.getAsJsonObject().get("argument1"));
            var limited = new JsonObject();
            limited.addProperty("type", "minecraft:range_choice");
            limited.addProperty("input", "rtg:terrain/y");
            limited.addProperty("min_inclusive", GenerationProtection.MAX_CAVE_Y + 1);
            limited.addProperty("max_exclusive", 1000000);
            if (MountainCaves.enabled()) {
                if (protectCaveEntrances) {
                    limited.addProperty("when_in_range", "rtg:terrain/complete/caves/protected");
                }
                else {
                    limited.add("when_in_range", finalDensity.getAsJsonObject().get("argument1").deepCopy());
                }
            }
            else {
                limited.add("when_in_range", noCaves);
            }

            if (RiverPassageDensity.enabled() && tuning.world().undergroundRivers().enabled()) {
                limited.add("when_in_range", passageMinimum(limited.get("when_in_range")));
                var lower = finalDensity.getAsJsonObject();
                lower.add("argument2", passageMinimum(lower.get("argument2")));
            }

            limited.add("when_out_of_range", finalDensity);
            router.add("final_density", limited);
            router.addProperty("temperature", "rtg:terrain/complete/temperature");
            router.addProperty("vegetation", "rtg:terrain/complete/humidity");
            {
                var routing = new JsonObject();
                routing.addProperty("type", "rtg:river_routing");
                routing.addProperty("original", "rtg:terrain/overworld/ridges");
                routing.addProperty("river", "rtg:terrain/complete/river_signal");
                routing.addProperty("lake", "rtg:terrain/complete/lake_noise");
                routing.addProperty("marsh", "rtg:terrain/complete/swamp_influence");
                if (RiverPassageDensity.enabled() && tuning.world().undergroundRivers().enabled()) {
                    routing.addProperty("passage", "rtg:terrain/complete/river_passage");
                    routing.addProperty("passage_water", "rtg:terrain/complete/river_passage_water");
                }

                router.add("ridges", routing);
            }

        }

        if (tuning.complete()) {
            applySurfaceDefaults(settings.getAsJsonObject("surface_rule"), false);
            GrovePowderSnowRules.apply(settings.getAsJsonObject("surface_rule"));
        }

        var inheritedSurface = settings.get("surface_rule");
        var legacy = tuning.surface().ground().legacy();
        if (tuning.complete()) {
            settings.add("surface_rule", BadlandsSurfaceRule.apply(settings.get("surface_rule"),
                settings.get("sea_level").getAsInt(), tuning.surface()));
        }

        settings.add("surface_rule",
            BaseSurfaceRules.apply(settings.get("surface_rule"), legacy.base(),
                settings.get("sea_level").getAsInt()));
        settings.add("surface_rule", BiomeSurfaceRule.wrap(settings.get("surface_rule"),
            settings.get("sea_level").getAsInt(), legacy));
        if (tuning.complete()) {
            settings.add("surface_rule",
                RockSurfaceRules.apply(settings.get("surface_rule"), tuning.mountain(), tuning.surface().rocks()));
        }

        settings.add("surface_rule", BiomeSurfaceRule.route(inheritedSurface, settings.get("surface_rule"),
            settings.get("sea_level").getAsInt(), tuning.surface().ground()));
        if (tuning.complete()) {
            settings.add("surface_rule",
                OceanSurfaceRule.apply(settings.get("surface_rule"), settings.get("sea_level").getAsInt(),
                    tuning.surface().oceanMaterials()));
        }

        if (tuning.complete() && CoastalCliffs.enabled()
            && tuning.coast().cliffs().surfaces() == GenerationSettings.CliffSurface.STYLED) {
            settings.add("surface_rule", CoastalCliffSurfaceRule.prepend(settings.get("surface_rule"),
                settings.get("sea_level").getAsInt(), tuning.coast()));
        }

        // Preliminary-surface density and its search bound already reference the same offset/factor.
        return settings;
    }

    private static JsonObject passageMinimum(JsonElement original) {

        var result = new JsonObject();
        result.addProperty("type", "minecraft:min");
        result.add("argument1", original);
        result.addProperty("argument2", "rtg:terrain/complete/river_passage");
        return result;
    }

    private static JsonElement withoutNoiseCaves(JsonElement value) {

        if (value.isJsonArray()) {
            var a = new JsonArray();
            for (var child : value.getAsJsonArray()) {
                a.add(withoutNoiseCaves(child));
            }

            return a;
        }

        if (!value.isJsonObject()) {
            return value.deepCopy();
        }

        var obj = value.getAsJsonObject();
        if (obj.has("type") && obj.get("type").getAsString().equals("minecraft:range_choice")
            && obj.has("input") && obj.get("input").toString().contains("rtg:terrain/base/sloped_cheese")) {
            return obj.get("input").deepCopy();
        }

        var out = new JsonObject();
        for (var entry : obj.entrySet()) {
            out.add(entry.getKey(), withoutNoiseCaves(entry.getValue()));
        }

        return out;
    }

    /**
     * Adjust both final and preliminary density consistently, preserving other gradients.
     */
    private static void moveUpperFade(JsonElement value, int start, int end) {

        if (value.isJsonArray()) {
            for (var child : value.getAsJsonArray()) {
                moveUpperFade(child, start, end);
            }

            return;
        }

        if (!value.isJsonObject()) {
            return;
        }

        var obj = value.getAsJsonObject();
        if (obj.has("type") && obj.get("type").getAsString().equals("minecraft:y_clamped_gradient")
            && obj.get("from_y").getAsInt() == 240 && obj.get("to_y").getAsInt() == 256
            && obj.get("from_value").getAsDouble() == 1 && obj.get("to_value").getAsDouble() == 0) {
            obj.addProperty("from_y", start);
            obj.addProperty("to_y", end);
            return;
        }

        for (var child : obj.entrySet()) {
            moveUpperFade(child.getValue(), start, end);
        }
    }

    private static void applySurfaceDefaults(JsonObject rule, boolean filler) {

        if (rule.has("sequence")) {
            for (JsonElement child : rule.getAsJsonArray("sequence")) {
                applySurfaceDefaults(child.getAsJsonObject(), filler);
            }
        }
        else if (rule.has("if_true")) {
            JsonObject condition = rule.getAsJsonObject("if_true");
            JsonObject next = rule.getAsJsonObject("then_run");
            String type = condition.get("type").getAsString();
            if (type.equals("minecraft:stone_depth") && condition.get("surface_type").getAsString().equals("floor")) {
                filler = condition.get("add_surface_depth").getAsBoolean();
            }

            if (filler && new JsonPrimitive("minecraft:grove").equals(condition.get("biome_is"))) {

                // Use the vanilla filler fallback. Explicit base-surface overrides take priority later.
                JsonArray choices = next.getAsJsonArray("sequence");
                rule.add("then_run", choices.get(choices.size() - 1));
            }
            else {
                applySurfaceDefaults(next, filler);
            }
        }
        else if (rule.has("result_state")) {
            JsonObject state = rule.getAsJsonObject("result_state");
            if (state.get("Name").getAsString().equals("minecraft:calcite")) {
                state.addProperty("Name", "minecraft:stone");
            }
        }
    }

}
