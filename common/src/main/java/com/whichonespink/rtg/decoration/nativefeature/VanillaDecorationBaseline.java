package com.whichonespink.rtg.decoration.nativefeature;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonParser;

/**
 * Loads the frozen per-biome feature ids used by recipe suppression.
 *
 * <p>The bundled decoration-baseline.json defines which features count as original vanilla decorations.
 * Membership isn't inferred from namespaces or the currently installed biome settings, so later additions
 * aren't silently included in the vanilla bulk action.
 *
 * <p>The immutable lookup is loaded once. Missing biome entries return an empty set, while a missing or
 * invalid baseline resource fails initialization.
 */
public final class VanillaDecorationBaseline {

    private static final Map<String, Set<String>> BASE = load();

    private static Map<String, Set<String>> load() {

        try (var in = VanillaDecorationBaseline.class.getResourceAsStream("/decoration-baseline.json")) {
            var root = JsonParser.parseString(new String(java.util.Objects.requireNonNull(in).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var map = new HashMap<String, Set<String>>();
            for (var entry : root.entrySet()) {
                var ids = new HashSet<String>();
                for (var value : entry.getValue().getAsJsonArray()) {
                    ids.add(value.getAsString());
                }

                map.put(entry.getKey(), Set.copyOf(ids));
            }

            return Map.copyOf(map);
        }
        catch (Exception exception) {
            throw new IllegalStateException("Cannot load decoration baseline", exception);
        }
    }

    public static boolean contains(String biome, String id) {

        return BASE.getOrDefault(biome, Set.of()).contains(id);
    }

    public static Set<String> features(String biome) {

        return BASE.getOrDefault(biome, Set.of());
    }
}
