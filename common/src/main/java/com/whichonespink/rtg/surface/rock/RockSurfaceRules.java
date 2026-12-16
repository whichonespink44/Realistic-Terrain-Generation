package com.whichonespink.rtg.surface.rock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Applies explicit rock overrides to the native surface rules for each selected biome.
 * The original rule remains the fallback for unsupported materials and other biomes.
 */
public final class RockSurfaceRules {

    public static Map<String, JsonElement> noises(RockSurfaceSettings tuning) {

        var out = new LinkedHashMap<String, JsonElement>();
        String[] names = {"tuff", "gravel", "cobble"};
        int[] scales = {tuning.shadowMixScaleExponent(), tuning.gentleSlopeScaleExponent(),
            tuning.remainingMixOneScaleExponent()};
        for (int i = 0; i < 3; i++) {
            out.put("mountain_" + names[i], JsonParser.parseString(
                "{\"firstOctave\":" + (-scales[i]) + ",\"amplitudes\":[1.0]}"));
        }

        out.put("mountain_andesite", JsonParser.parseString(
            "{\"firstOctave\":" + (-tuning.remainingMixTwoScaleExponent()) + ",\"amplitudes\":[1.0,0.35]}"));
        return out;
    }

    private static String prefix(String biome) {

        return "surface/" + biome.replace(':', '/') + "/";
    }

    public static Map<String, JsonElement> noises(RockSurfaceSettings global, Map<String, RockSurfaceSettings> overrides) {

        var out = new LinkedHashMap<>(noises(global));
        for (var entry : new TreeMap<>(overrides).entrySet()) {
            noises(entry.getValue()).forEach((key, value) -> out.put(prefix(entry.getKey()) + key, value));
        }

        return out;
    }

    public static JsonElement apply(JsonElement original, Map<String, RockSurfaceSettings> overrides) {

        var rules = new ArrayList<JsonElement>();
        for (var entry : new TreeMap<>(overrides).entrySet()) {
            var tuning = entry.getValue();
            if (!tuning.enabled()) {
                continue;
            }

            var condition = new JsonObject();
            condition.addProperty("type", "minecraft:biome");
            var ids = new JsonArray();
            ids.add(entry.getKey());
            condition.add("biome_is", ids);

            var mix = mix(tuning, prefix(entry.getKey()));
            var scoped = rewriteWith(original, mix, tuning);
            if (tuning.ground().contains("minecraft:stone")) {
                scoped = sequence(scoped, mix);
            }

            rules.add(when(condition.toString(), scoped));
        }

        if (rules.isEmpty()) {
            return original;
        }

        rules.add(original.deepCopy());
        return sequence(rules.toArray(JsonElement[]::new));
    }

    private static boolean eligibleGround(JsonObject rule, RockSurfaceSettings tuning) {

        if (!rule.has("type")) {
            return false;
        }

        String type = rule.get("type").getAsString();
        if (type.equals("rtg:surface_material")) {
            return tuning.ground().contains(rule.get("block").getAsString());
        }

        return type.equals("minecraft:block")
            && tuning.ground().contains(rule.getAsJsonObject("result_state").get("Name").getAsString());
    }

    private static JsonElement rewriteWith(JsonElement element, JsonElement mix, RockSurfaceSettings tuning) {

        if (element.isJsonArray()) {
            var a = new JsonArray();
            for (var child : element.getAsJsonArray()) {
                a.add(rewriteWith(child, mix, tuning));
            }

            return a;
        }

        if (!element.isJsonObject()) {
            return element.deepCopy();
        }

        var json = element.getAsJsonObject();
        if (eligibleGround(json, tuning)) {
            return sequence(mix.deepCopy(), json.deepCopy());
        }

        var out = new JsonObject();
        for (var entry : json.entrySet()) {
            out.add(entry.getKey(), rewriteWith(entry.getValue(), mix, tuning));
        }

        return out;
    }

    private static JsonElement mix(RockSurfaceSettings tuning, String prefix) {

        var shadow = sequence(patch(prefix, "tuff", tuning.shadowMixAmount(), material(tuning, 1)), block(material(tuning, 0)));
        if (tuning.transitionSoftness() > 0) {
            shadow = sequence(shadeNoise(tuning, tuning.shadowCutoff() + tuning.transitionSoftness(), shadow), block(material(tuning, 1)));
        }

        String slope = "{\"type\":\"rtg:local_slope\"" + (tuning.minimumSlopeDegrees() == 45 ? "" : ",\"minimum\":" + Math.tan(Math.toRadians(tuning.minimumSlopeDegrees()))) + "}";
        JsonElement shadows = when(slope, shadeNoise(tuning, tuning.shadowCutoff(), shadow));

        // A stable, one-block gravel veneer: reject the underside of thin overhangs.
        var gravel = when("{\"type\":\"minecraft:not\",\"invert\":" + slope + "}",
            when("{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"floor\"}",
                when("{\"type\":\"minecraft:not\",\"invert\":{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"ceiling\"}}",
                    patch(prefix, "gravel", tuning.gentleSlopeMixAmount(), material(tuning, 2)))));
        JsonElement rule = sequence(shadows, gravel, patch(prefix, "cobble", tuning.remainingMixOneAmount(), material(tuning, 3)), patch(prefix, "andesite", tuning.remainingMixTwoAmount(), material(tuning, 4)));
        if (tuning.treatmentValue() >= .5) {
            var layered = new JsonObject();
            layered.addProperty("type", "rtg:layered_rock");
            layered.add("tuning", new Gson().toJsonTree(tuning));
            rule = layered;
        }

        rule = when("{\"type\":\"minecraft:stone_depth\",\"offset\":" + (tuning.paintDepth() - 1) + ",\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"floor\"}", rule);
        rule = when("{\"type\":\"minecraft:y_above\",\"anchor\":{\"absolute\":" + tuning.minimumAltitude() + "},\"surface_depth_multiplier\":0,\"add_stone_depth\":false}", rule);
        return when("{\"type\":\"minecraft:above_preliminary_surface\"}", rule);
    }

    private static JsonElement shadeNoise(RockSurfaceSettings tuning, double cutoff, JsonElement rule) {

        return tuning.patternScale() == 1 ? noise("minecraft:surface", cutoff, rule) : when("{\"type\":\"rtg:shading_noise\",\"cutoff\":" + cutoff + ",\"scale\":" + tuning.patternScale() + "}", rule);
    }

    private static JsonElement patch(String prefix, String name, double amount, String material) {

        if (amount <= 0) {
            return sequence();
        }

        return amount >= 1 ? block(material) : noise("rtg:" + prefix + "mountain_" + name, .8 - 1.6 * amount, block(material));
    }

    private static JsonElement noise(String name, double cutoff, JsonElement rule) {

        return when("{\"type\":\"minecraft:noise_threshold\",\"is_3d\":" + name.endsWith("/mountain_andesite") + ",\"noise\":\"" + name + "\",\"min_threshold\":" + cutoff + ",\"max_threshold\":1.7976931348623157e308}", rule);
    }

    private static String material(RockSurfaceSettings tuning, int slot) {

        String id = tuning.material(slot);

        // Missing optional mod materials must not make the world's registry fail to load.
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(net.minecraft.resources.Identifier.parse(id)) ? id : RockSurfaceSettings.DEFAULT_MATERIALS.get(slot);
    }

    private static JsonElement block(String name) {

        var out = new JsonObject();
        out.addProperty("type", "minecraft:block");
        var state = new JsonObject();
        state.addProperty("Name", name);
        out.add("result_state", state);
        return out;
    }

    private static JsonElement when(String condition, JsonElement rule) {

        var out = new JsonObject();
        out.addProperty("type", "minecraft:condition");
        out.add("if_true", JsonParser.parseString(condition));
        out.add("then_run", rule);
        return out;
    }

    private static JsonElement sequence(JsonElement... rules) {

        var out = new JsonObject();
        out.addProperty("type", "minecraft:sequence");
        var list = new JsonArray();
        for (var rule : rules) {
            list.add(rule);
        }

        out.add("sequence", list);
        return out;
    }

    private RockSurfaceRules() {

    }
}
