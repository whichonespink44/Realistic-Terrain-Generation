package com.whichonespink.rtg.decoration.feature.tree;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

import com.google.gson.JsonParser;

import com.whichonespink.rtg.Rtg;

/**
 * Authored display names; recipe identifiers remain the TreeType identifiers.
 */
public final class TreeNames {

    public record Names(String primary, String friendly) {

        public Names {

            primary = primary.strip();
            friendly = friendly.strip();
            if (primary.isEmpty() || primary.length() > 100 || friendly.length() > 100
                || primary.chars().anyMatch(Character::isISOControl)
                || friendly.chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Use a base name and at most 100 printable characters per name");
            }
        }

        public String label() {

            return friendly.isEmpty() ? primary : primary + " / " + friendly;
        }
    }

    private static volatile Map<TreeType, Names> names = load();

    public static Names get(TreeType tree) {

        Names authored = names.get(tree);
        if (authored != null) {
            return authored;
        }

        String[] original = tree.label.split(" / ", 2);
        return new Names(original[0], original.length == 2 ? original[1] : "");
    }

    public static String label(TreeType tree) {

        return get(tree).label();
    }

    public static synchronized void update(TreeType tree, Names value) {

        Map<TreeType, Names> copy = new EnumMap<>(TreeType.class);
        copy.putAll(names);
        copy.put(tree, value);
        names = Map.copyOf(copy);
    }

    private static Map<TreeType, Names> load() {

        Map<TreeType, Names> result = new EnumMap<>(TreeType.class);
        try (var stream = TreeNames.class.getResourceAsStream("/assets/rtg/tree_names.json")) {
            if (stream != null) {
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    var object = JsonParser.parseReader(reader).getAsJsonObject();
                    for (var entry : object.entrySet()) {
                        var value = entry.getValue().getAsJsonObject();
                        result.put(TreeType.valueOf(entry.getKey()),
                            new Names(value.get("primary").getAsString(), value.get("friendly").getAsString()));
                    }
                }
            }
        }
        catch (Exception exception) {
            Rtg.LOGGER.error("Could not load authored tree names", exception);
        }

        return Map.copyOf(result);
    }

    private TreeNames() {

    }
}
