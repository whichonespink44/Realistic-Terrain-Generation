package com.whichonespink.rtg.terrain;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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

}
