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
 * Assembles rock-treatment surface rules and their noise resources from global and per-biome settings.
 * It rewrites eligible block outcomes in native rule JSON, preserving the original outcome as a fallback.
 *
 * <p>Biome overrides receive their own scoped rules and noise IDs. The global treatment excludes those
 * biomes, including disabled overrides. Ground IDs select which existing outcomes can be replaced, with an
 * additional fallback mix when stone is eligible. Biome, altitude, preliminary-surface and depth conditions
 * bound the treatment. Layered and cover modes delegate material selection to RockSurfaceRule.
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

    public static JsonElement apply(JsonElement original, RockSurfaceSettings global, Map<String, RockSurfaceSettings> overrides) {

        if (overrides.isEmpty()) {
            return apply(original, global);
        }

        var rules = new ArrayList<JsonElement>();
        var ids = new JsonArray();
        for (var entry : new TreeMap<>(overrides).entrySet()) {
            ids.add(entry.getKey());
            var condition = new JsonObject();
            condition.addProperty("type", "minecraft:biome");
            var one = new JsonArray();
            one.add(entry.getKey());
            condition.add("biome_is", one);
            rules.add(when(condition.toString(), applyFor(original, entry.getValue(), prefix(entry.getKey()), entry.getKey())));
        }

        var excluded = new JsonObject();
        excluded.addProperty("type", "minecraft:biome");
        excluded.add("biome_is", ids);
        var outside = new JsonObject();
        outside.addProperty("type", "minecraft:not");
        outside.add("invert", excluded);
        rules.add(when(outside.toString(), apply(original, global)));
        rules.add(original.deepCopy());
        return sequence(rules.toArray(JsonElement[]::new));
    }

    private static JsonElement applyFor(JsonElement original, RockSurfaceSettings tuning, String prefix, String biome) {

        if (!tuning.enabled()) {
            return original.deepCopy();
        }

        var mix = customMix(tuning, prefix, biome);
        return tuning.ground().contains("minecraft:stone") ? sequence(rewriteWith(original, mix, tuning), mix) : rewriteWith(original, mix, tuning);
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

    private static JsonElement customMix(RockSurfaceSettings tuning, String prefix, String biome) {

        return remapMix(mix(tuning), prefix, biome);
    }

    private static JsonElement remapMix(JsonElement element, String prefix, String biome) {

        if (element.isJsonArray()) {
            var out = new JsonArray();
            for (var child : element.getAsJsonArray()) {
                out.add(remapMix(child, prefix, biome));
            }

            return out;
        }

        if (!element.isJsonObject()) {
            return element.deepCopy();
        }

        var out = element.getAsJsonObject().deepCopy();
        if (out.has("biome_is")) {
            var ids = new JsonArray();
            ids.add(biome);
            out.add("biome_is", ids);
        }

        if (out.has("noise") && out.get("noise").isJsonPrimitive() && out.get("noise").getAsString().startsWith("rtg:mountain_")) {
            out.addProperty("noise", "rtg:" + prefix + out.get("noise").getAsString().substring(4));
        }

        for (var key : new ArrayList<>(out.keySet())) {
            if (out.get(key).isJsonObject() || out.get(key).isJsonArray()) {
                out.add(key, remapMix(out.get(key), prefix, biome));
            }
        }

        return out;
    }

    public static JsonElement apply(JsonElement original) {

        return apply(original, RockSurfaceSettings.defaults());
    }

    public static JsonElement apply(JsonElement original, RockSurfaceSettings tuning) {

        if (!tuning.enabled()) {
            return original.deepCopy();
        }
        else if (tuning.ground().contains("minecraft:stone")) {
            return sequence(rewrite(original, tuning), mix(tuning));
        }
        else {
            return rewrite(original, tuning);
        }
    }

    private static JsonElement rewrite(JsonElement value, RockSurfaceSettings tuning) {

        if (value.isJsonArray()) {
            var out = new JsonArray();
            for (var child : value.getAsJsonArray()) {
                out.add(rewrite(child, tuning));
            }

            return out;
        }

        if (!value.isJsonObject()) {
            return value.deepCopy();
        }

        var json = value.getAsJsonObject();
        if (eligibleGround(json, tuning)) {
            return sequence(mix(tuning), json.deepCopy());
        }

        var out = new JsonObject();
        for (var entry : json.entrySet()) {
            out.add(entry.getKey(), rewrite(entry.getValue(), tuning));
        }

        return out;
    }

    private static JsonElement mix(RockSurfaceSettings tuning) {

        var shadow = sequence(patch("tuff", tuning.shadowMixAmount(), material(tuning, 1)), block(material(tuning, 0)));
        if (tuning.transitionSoftness() > 0) {
            shadow = sequence(shadeNoise(tuning, tuning.shadowCutoff() + tuning.transitionSoftness(), shadow), block(material(tuning, 1)));
        }

        String slope = "{\"type\":\"rtg:local_slope\"" + (tuning.minimumSlopeDegrees() == 45 ? "" : ",\"minimum\":" + Math.tan(Math.toRadians(tuning.minimumSlopeDegrees()))) + "}";
        JsonElement shadows = when(slope, shadeNoise(tuning, tuning.shadowCutoff(), shadow));

        // A stable, one-block gravel veneer: reject the underside of thin overhangs.
        var gravel = when("{\"type\":\"minecraft:not\",\"invert\":" + slope + "}",
            when("{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"floor\"}",
                when("{\"type\":\"minecraft:not\",\"invert\":{\"type\":\"minecraft:stone_depth\",\"offset\":0,\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"ceiling\"}}",
                    patch("gravel", tuning.gentleSlopeMixAmount(), material(tuning, 2)))));
        JsonElement rule = sequence(shadows, gravel, patch("cobble", tuning.remainingMixOneAmount(), material(tuning, 3)), patch("andesite", tuning.remainingMixTwoAmount(), material(tuning, 4)));
        if (tuning.treatmentValue() >= .5) {
            var layered = new JsonObject();
            layered.addProperty("type", "rtg:layered_rock");
            layered.add("tuning", new Gson().toJsonTree(tuning));
            rule = layered;
        }

        rule = when("{\"type\":\"minecraft:stone_depth\",\"offset\":" + (tuning.paintDepth() - 1) + ",\"add_surface_depth\":false,\"secondary_depth_range\":0,\"surface_type\":\"floor\"}", rule);
        rule = when("{\"type\":\"minecraft:y_above\",\"anchor\":{\"absolute\":" + tuning.minimumAltitude() + "},\"surface_depth_multiplier\":0,\"add_stone_depth\":false}", rule);
        rule = when("""
            {"type":"minecraft:biome","biome_is":["minecraft:stony_peaks","minecraft:jagged_peaks",
            "minecraft:frozen_peaks","minecraft:snowy_slopes","minecraft:windswept_hills",
            "minecraft:windswept_gravelly_hills","minecraft:windswept_forest"]}
            """, rule);
        return when("{\"type\":\"minecraft:above_preliminary_surface\"}", rule);
    }

    private static JsonElement shadeNoise(RockSurfaceSettings tuning, double cutoff, JsonElement rule) {

        return tuning.patternScale() == 1 ? noise("minecraft:surface", cutoff, rule) : when("{\"type\":\"rtg:shading_noise\",\"cutoff\":" + cutoff + ",\"scale\":" + tuning.patternScale() + "}", rule);
    }

    private static JsonElement patch(String name, double amount, String material) {

        if (amount <= 0) {
            return sequence();
        }

        return amount >= 1 ? block(material) : noise("rtg:mountain_" + name, .8 - 1.6 * amount, block(material));
    }

    private static JsonElement noise(String name, double cutoff, JsonElement rule) {

        return when("{\"type\":\"minecraft:noise_threshold\",\"is_3d\":" + name.equals("rtg:mountain_andesite") + ",\"noise\":\"" + name + "\",\"min_threshold\":" + cutoff + ",\"max_threshold\":1.7976931348623157e308}", rule);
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
