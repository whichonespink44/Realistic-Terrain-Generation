package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * Loads the bundled JSON that provides the starting point for RTG's terrain generation.
 *
 * <p>The terrain baseline contains the density functions and generator settings used by
 * {@link TerrainFunctions} and {@link TerrainSettingsBuilder}. The additional terrain noise definitions
 * are loaded from RTG's worldgen resources for use when writing a terrain data pack.
 *
 * <p>Each call parses a fresh copy. Callers can modify the returned JSON without changing the bundled
 * baseline or another build's inputs. This class doesn't cache parsed objects, apply generation settings
 * or resolve references between functions. Missing resources are reported as IOExceptions rather than
 * silently replaced with defaults.
 */
public final class TerrainResources {

    private TerrainResources() {

    }

    static JsonElement json(String path) throws IOException {

        try (var in = TerrainResources.class.getResourceAsStream("/terrain-baseline/" + path + ".json")) {
            if (in == null) {
                throw new IOException("Missing locked baseline " + path);
            }

            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    public static JsonObject read(String path) throws IOException {

        return json(path).getAsJsonObject();
    }

    public static Map<String, JsonElement> terrainNoises() throws IOException {

        var result = new LinkedHashMap<String, JsonElement>();
        for (String name : new String[]{"uplands", "slope_folds", "escarpment", "contour_detail"}) {
            try (var in = TerrainResources.class.getResourceAsStream(
                "/data/rtg/worldgen/noise/terrain/" + name + ".json")) {
                if (in == null) {
                    throw new IOException("Missing terrain noise " + name);
                }

                result.put("terrain/" + name,
                    JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
            }
        }

        return result;
    }

    public static JsonElement deepElementReplace(JsonElement json, Map<JsonElement, JsonElement> elementMap) {

        return deepReplace(json, elementMap::get);
    }

    public static JsonElement deepStringReplace(JsonElement json, Map<String, JsonElement> map) {

        return deepReplace(json, element -> {
            if (!element.isJsonPrimitive()) return null;

            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (!primitive.isString()) return null;

            String string = primitive.getAsString();
            return map.get(string);
        });
    }

    public static JsonElement deepReplace(JsonElement json, Function<JsonElement, JsonElement> elementMapper) {

        var mapped = elementMapper.apply(json);
        if (mapped != null) {
            return mapped;
        }

        if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            var result = new JsonObject();
            for (var entry : object.entrySet()) {
                result.add(entry.getKey(), deepReplace(entry.getValue(), elementMapper));
            }
            return result;
        }

        if (json.isJsonArray()) {
            JsonArray array = json.getAsJsonArray();
            var result = new JsonArray();
            for (var entry : array) {
                result.add(deepReplace(entry, elementMapper));
            }
            return result;
        }

        return json;
    }

    public static boolean containsAnyString(JsonElement json, Set<String> strings) {

        return containsAny(json, element -> {
            if (!element.isJsonPrimitive()) return false;

            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (!primitive.isString()) return false;

            String string = primitive.getAsString();
            return strings.contains(string);
        });
    }

    public static boolean containsAny(JsonElement json, Predicate<JsonElement> predicate) {

        if (predicate.test(json)) {
            return true;
        }

        if (json.isJsonObject()) {
            JsonObject object = json.getAsJsonObject();
            for (var entry : object.entrySet()) {
                if (containsAny(entry.getValue(), predicate)) {
                    return true;
                }
            }
        }

        if (json.isJsonArray()) {
            JsonArray array = json.getAsJsonArray();
            for (var entry : array) {
                if (containsAny(entry, predicate)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static void assignIn(JsonObject target, JsonObject source) {
        for (var entry : source.entrySet()) {
            target.add(entry.getKey(), entry.getValue());
        }
    }

}
