package com.whichonespink.rtg.config;

import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

/**
 * Describes one scalar config setting for validation and the client editor.
 * The file and dotted key identify its document path, while category and translation key connect it
 * to the UI. The default value's type selects boolean or bounded numeric validation.
 *
 * <p>The inverted flag lets a positive UI label represent a stored suppression switch. Editors apply
 * that inversion when displaying and saving booleans. This metadata doesn't read files or mutate
 * runtime settings.
 */
public record ConfigSetting(String file, String category, String key, boolean inverted,
                            JsonPrimitive defaultValue, double minimum, double maximum) {

    public List<String> path() {

        return List.of(key.split("\\."));
    }

    public String id() {

        return file + "." + key;
    }

    public String translation() {

        return "rtg.config.setting." + id();
    }

    public boolean numeric() {

        return defaultValue.isNumber();
    }

    public boolean accepts(JsonElement value) {

        if (value == null || !value.isJsonPrimitive()) {
            return false;
        }

        var primitive = value.getAsJsonPrimitive();
        if (!numeric()) {
            return primitive.isBoolean();
        }

        if (!primitive.isNumber()) {
            return false;
        }

        double number = primitive.getAsDouble();
        return Double.isFinite(number) && number >= minimum && number <= maximum;
    }
}
