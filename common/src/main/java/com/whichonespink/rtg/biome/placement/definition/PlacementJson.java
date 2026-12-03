package com.whichonespink.rtg.biome.placement.definition;

import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Shared validation helpers for placement-definition parsers. They reject non-finite numbers, invalid integer
 * priorities, malformed namespaced IDs and unrecognised object fields.
 *
 * <p>These are individual checks, not a complete schema validator. The field check doesn't require every
 * allowed field to be present, and the ID check validates syntax without looking up a registry entry.
 * Each parser remains responsible for reading required fields and validating its own relationships.
 */
public final class PlacementJson {

    public static int integer(JsonElement value) {

        double n = finite(value.getAsDouble());
        if (n != Math.rint(n) || n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Expected integer priority");
        }

        return (int) n;
    }

    public static double finite(double value) {

        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("Non-finite threshold");
        }

        return value;
    }

    public static String id(String id) {

        if (!id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) {
            throw new IllegalArgumentException("Expected namespaced ID: " + id);
        }

        return id;
    }

    /**
     * Rejects unknown fields. Required fields and their value types are checked by the caller.
     */
    public static void fields(JsonObject object, String... allowed) {

        var names = Set.of(allowed);
        for (String key : object.keySet()) {
            if (!names.contains(key)) {
                throw new IllegalArgumentException("Unknown placement field: " + key);
            }
        }
    }

    private PlacementJson() {

    }
}
