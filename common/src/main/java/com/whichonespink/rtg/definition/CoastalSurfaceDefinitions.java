package com.whichonespink.rtg.definition;

import com.google.gson.JsonObject;

/**
 * Separates public surface controls from the compatible saved coast representation.
 */
final class CoastalSurfaceDefinitions {

    private CoastalSurfaceDefinitions() {

    }

    private static JsonObject object(JsonObject parent, String name) {

        var value = parent.get(name);
        if (value == null) {
            return null;
        }

        if (!value.isJsonObject()) {
            throw new IllegalArgumentException(name + " must be an object");
        }

        return value.getAsJsonObject();
    }

    static void split(JsonObject terrain, JsonObject surface) {

        var coast = object(terrain, "coast");
        var controls = object(surface, "coastalCliffs");
        if (controls == null) {
            controls = new JsonObject();
        }

        if (coast != null) {
            if (coast.has("palettes")) {
                controls.add("palettes", coast.remove("palettes"));
            }

            var cliffs = object(coast, "cliffs");
            if (cliffs != null && cliffs.has("surfaces")) {
                controls.add("surfaces", cliffs.remove("surfaces"));
            }
        }

        surface.add("coastalCliffs", controls);
    }

    static void restore(JsonObject terrain, JsonObject surface) {

        var controls = surface.remove("coastalCliffs");
        if (controls == null) {
            return;
        }

        var value = controls.getAsJsonObject();
        var coast = object(terrain, "coast");
        if (coast == null) {
            coast = new JsonObject();
            terrain.add("coast", coast);
        }

        if (value.has("palettes")) {
            coast.add("palettes", value.get("palettes"));
        }

        if (value.has("surfaces")) {
            var cliffs = object(coast, "cliffs");
            if (cliffs == null) {
                cliffs = new JsonObject();
                coast.add("cliffs", cliffs);
            }

            cliffs.add("surfaces", value.get("surfaces"));
        }
    }
}
