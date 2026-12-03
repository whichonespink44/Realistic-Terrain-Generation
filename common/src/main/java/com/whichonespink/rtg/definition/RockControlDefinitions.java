package com.whichonespink.rtg.definition;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;

/**
 * Converts definition controls without changing the saved rock-settings representation.
 */
final class RockControlDefinitions {

    private RockControlDefinitions() {

    }

    static void named(JsonObject surface) {

        convert(surface.get("mountain"), true);
        var rocks = surface.get("rocks");
        if (rocks != null && rocks.isJsonObject()) {
            for (var entry : rocks.getAsJsonObject().entrySet()) {
                convert(entry.getValue(), true);
            }
        }
    }

    static void saved(JsonObject surface) {

        convert(surface.get("mountain"), false);
        var rocks = surface.get("rocks");
        if (rocks != null && rocks.isJsonObject()) {
            for (var entry : rocks.getAsJsonObject().entrySet()) {
                convert(entry.getValue(), false);
            }
        }
    }

    private static void convert(JsonElement element, boolean named) {

        if (element == null || !element.isJsonObject()) {
            return;
        }

        var rock = element.getAsJsonObject();
        var values = rock.get("values");
        if (values == null) {
            return;
        }

        if (values.isJsonArray()) {
            for (var value : values.getAsJsonArray()) {
                requireNumber(value);
            }

            if (named) {
                var legacy = values.getAsJsonArray();
                int size = legacy.size();
                if (size != 9 && size != 11 && size != 14 && size != 20 && size != 29 && size != 31
                    && size != RockSurfaceSettings.COUNT) {
                    throw new IllegalArgumentException("Invalid legacy rock control count: " + size);
                }

                var defaults = RockSurfaceSettings.defaults();
                var controls = new JsonObject();
                for (int index = 0; index < RockSurfaceSettings.COUNT; index++) {
                    if (index < size) {
                        controls.add(RockSurfaceSettings.controlId(index), legacy.get(index).deepCopy());
                    }
                    else {
                        controls.addProperty(RockSurfaceSettings.controlId(index), defaults.v(index));
                    }
                }

                rock.add("values", controls);
            }

            return;
        }

        if (!values.isJsonObject()) {
            throw new IllegalArgumentException("Rock values must be named controls or a legacy array");
        }

        var controls = values.getAsJsonObject();
        for (var entry : controls.entrySet()) {
            boolean known = false;
            for (int index = 0; index < RockSurfaceSettings.COUNT; index++) {
                if (RockSurfaceSettings.controlId(index).equals(entry.getKey())) {
                    known = true;
                    break;
                }
            }

            if (!known) {
                throw new IllegalArgumentException("Unknown rock control: " + entry.getKey());
            }

            requireNumber(entry.getValue());
        }

        if (!named) {
            var defaults = RockSurfaceSettings.defaults();
            var array = new JsonArray();
            for (int index = 0; index < RockSurfaceSettings.COUNT; index++) {
                String name = RockSurfaceSettings.controlId(index);
                if (controls.has(name)) {
                    array.add(controls.get(name).deepCopy());
                }
                else {
                    array.add(defaults.v(index));
                }
            }

            rock.add("values", array);
        }
    }

    private static void requireNumber(JsonElement value) {

        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
            || !Double.isFinite(value.getAsDouble())) {
            throw new IllegalArgumentException("Rock controls require finite numbers");
        }
    }
}
