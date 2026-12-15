package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.util.Set;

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

import static com.whichonespink.rtg.terrain.TerrainResources.assignIn;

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
        var router = settings.getAsJsonObject("noise_router");
        assignIn(router, TerrainResources.read("base/router"));

        router.addProperty("erosion", "rtg:terrain/complete/region");
        router.addProperty("depth", "rtg:terrain/base/depth");

        // Keep the lower graph intact; select the world's upper cave policy.
        var finalDensity = router.get("final_density").deepCopy();
        var noCaves = withoutNoiseCaves(finalDensity.getAsJsonObject().get("argument1"));
        var limited = new JsonObject();
        limited.addProperty("type", "minecraft:range_choice");
        limited.addProperty("input", "rtg:terrain/base/y");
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
            routing.addProperty("original", "rtg:terrain/base/ridges");
            routing.addProperty("river", "rtg:terrain/complete/river_signal");
            routing.addProperty("lake", "rtg:terrain/complete/lake_noise");
            routing.addProperty("marsh", "rtg:terrain/complete/swamp_influence");
            if (RiverPassageDensity.enabled() && tuning.world().undergroundRivers().enabled()) {
                routing.addProperty("passage", "rtg:terrain/complete/river_passage");
                routing.addProperty("passage_water", "rtg:terrain/complete/river_passage_water");
            }

            router.add("ridges", routing);
        }

        applySurfaceDefaults(settings.getAsJsonObject("surface_rule"), false);
        GrovePowderSnowRules.apply(settings.getAsJsonObject("surface_rule"));
        var inheritedSurface = settings.get("surface_rule");
        var legacy = tuning.surface().ground().legacy();
        settings.add("surface_rule", BadlandsSurfaceRule.apply(settings.get("surface_rule"),
            settings.get("sea_level").getAsInt(), tuning.surface()));

        settings.add("surface_rule",
            BaseSurfaceRules.apply(settings.get("surface_rule"), legacy.base(),
                settings.get("sea_level").getAsInt()));
        settings.add("surface_rule", BiomeSurfaceRule.wrap(settings.get("surface_rule"),
            settings.get("sea_level").getAsInt(), legacy));
        settings.add("surface_rule",
            RockSurfaceRules.apply(settings.get("surface_rule"), tuning.mountain(), tuning.surface().rocks()));

        settings.add("surface_rule", BiomeSurfaceRule.route(inheritedSurface, settings.get("surface_rule"),
            settings.get("sea_level").getAsInt(), tuning.surface().ground()));
        settings.add("surface_rule",
            OceanSurfaceRule.apply(settings.get("surface_rule"), settings.get("sea_level").getAsInt(),
                tuning.surface().oceanMaterials()));

        if (CoastalCliffs.enabled()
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
            && obj.has("input") && TerrainResources.containsAnyString(obj.get("input"), Set.of("rtg:terrain/base/sloped_cheese"))) {
            return obj.get("input").deepCopy();
        }

        var out = new JsonObject();
        for (var entry : obj.entrySet()) {
            out.add(entry.getKey(), withoutNoiseCaves(entry.getValue()));
        }

        return out;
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
