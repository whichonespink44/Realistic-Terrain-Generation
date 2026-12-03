package com.whichonespink.rtg.surface.rule;

import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.biome.SurfaceBleed;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Builds native surface-rule JSON for the authored top and filler overrides in SurfaceBook.
 * It assembles rules rather than placing blocks directly.
 *
 * <p>Overrides are ordered by biome ID and prepended to the original rule. Preliminary-surface and height
 * conditions limit their reach, with a lower threshold for palettes participating in shore blending.
 * A negative filler depth uses native surface depth. Empty overrides leave the original rule intact.
 */
public final class BaseSurfaceRules {

    public static JsonElement apply(JsonElement original, Map<String, SurfaceBook.Base> overrides, int sea) {

        if (overrides.isEmpty()) {
            return original;
        }

        var all = new ArrayList<JsonElement>();
        for (var entry : new TreeMap<>(overrides).entrySet()) {
            var b = entry.getValue();
            var rules = new ArrayList<JsonElement>();
            if (!b.top().isEmpty()) {
                rules.add(when(floor(0, false), block(b.top())));
            }

            if (!b.filler().isEmpty()) {
                rules.add(when(not(floor(0, false)),
                    when(floor(b.depth() < 0 ? 0 : b.depth(), b.depth() < 0), block(b.filler()))));
            }

            if (rules.isEmpty()) {
                continue;
            }

            var biome = new JsonObject();
            biome.addProperty("type", "minecraft:biome");
            var ids = new JsonArray();
            ids.add(entry.getKey());
            biome.add("biome_is", ids);
            int floor = SurfaceBleed.participates(entry.getKey()) ? sea - 4 : sea + 1;
            var element = JsonParser.parseString(
                "{\"type\":\"minecraft:y_above\",\"anchor\":{\"absolute\":" + floor + "},\"surface_depth_multiplier\":0,\"add_stone_depth\":true}");

            // Account for filler depth in the Y test so coastal filler does not stop at sea level.
            all.add(when(JsonParser.parseString("{\"type\":\"minecraft:above_preliminary_surface\"}"),
                when(biome, when(element, sequence(rules)))));
        }

        if (all.isEmpty()) {
            return original;
        }

        all.add(original);
        return sequence(all);
    }

    private static JsonElement floor(int offset, boolean depth) {

        return JsonParser.parseString(
            "{\"type\":\"minecraft:stone_depth\",\"offset\":" + offset + ",\"add_surface_depth\":" + depth + ",\"secondary_depth_range\":0,\"surface_type\":\"floor\"}");
    }

    private static JsonElement block(String id) {

        var json = new JsonObject();
        json.addProperty("type", "minecraft:block");
        var state = new JsonObject();
        state.addProperty("Name", id);
        json.add("result_state", state);
        return json;
    }

    private static JsonElement not(JsonElement condition) {

        var json = new JsonObject();
        json.addProperty("type", "minecraft:not");
        json.add("invert", condition);
        return json;
    }

    private static JsonElement when(JsonElement condition, JsonElement rule) {

        var json = new JsonObject();
        json.addProperty("type", "minecraft:condition");
        json.add("if_true", condition);
        json.add("then_run", rule);
        return json;
    }

    private static JsonElement sequence(List<JsonElement> rules) {

        var json = new JsonObject();
        json.addProperty("type", "minecraft:sequence");
        var a = new JsonArray();
        rules.forEach(a::add);
        json.add("sequence", a);
        return json;
    }

    private BaseSurfaceRules() {

    }
}
