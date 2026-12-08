package com.whichonespink.rtg.config;

import com.whichonespink.rtg.config.file.Json5ConfigFile;
import com.whichonespink.rtg.config.json5.Json5Document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;

/**
 * Reads typed settings from a loaded JSON5 document and collects validation warnings.
 * Values aren't coerced between booleans, strings and numbers. Missing values use the caller's default,
 * while invalid values also produce a warning with the file and qualified setting path.
 *
 * <p>Section readers share the same warning list. Invalid typed values fall back only in memory.
 * Json5ConfigFile owns file creation, default insertion, aliases and maintained help updates.
 *
 * <p>Loading a JSON5 file also warns when a sibling legacy JSON file exists. That older file isn't
 * read or imported automatically.
 */
public final class ConfigValues {

    private final Path file;
    private final String prefix;
    private final JsonObject values;
    private final List<String> warnings;
    private final boolean written;

    private ConfigValues(Path file, String prefix, JsonObject values, List<String> warnings, boolean written) {

        this.file = file;
        this.prefix = prefix;
        this.values = values;
        this.warnings = warnings;
        this.written = written;
    }

    public static Json5Document defaults(String source) {

        try {
            return Json5Document.parse(source);
        }
        catch (IOException exception) {
            throw new IllegalStateException("Invalid bundled RTG config defaults", exception);
        }
    }

    public static ConfigValues load(Path path, Json5Document defaults, Map<String, String> help) {

        return load(path, defaults, help, Map.of());
    }

    public static ConfigValues load(Path path, Json5Document defaults, Map<String, String> help,
                                    Map<String, String> aliases) {

        var loaded = Json5ConfigFile.load(path, defaults, defaults, help, aliases);
        var warnings = new ArrayList<>(loaded.warnings());
        String filename = path.getFileName().toString();
        if (filename.endsWith(".json5")) {
            Path legacy = path.resolveSibling(filename.substring(0, filename.length() - 1));
            if (Files.exists(legacy)) {
                warnings.add(legacy + ": legacy config is ignored; RTG now reads " + path
                    + ". Copy any wanted values into the new file using its documented keys.");
            }
        }

        return new ConfigValues(path, "", loaded.document().values(), warnings, loaded.written());
    }

    public ConfigValues section(String key) {

        var value = values.get(key);
        JsonObject section = new JsonObject();
        if (value != null) {
            if (value.isJsonObject()) {
                section = value.getAsJsonObject();
            }
            else {
                warn(key, "expected an object; using defaults for this section");
            }
        }

        return new ConfigValues(file, qualified(key) + ".", section, warnings, written);
    }

    public boolean bool(String key, boolean fallback) {

        var value = values.get(key);
        if (value == null) {
            return fallback;
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
            return value.getAsBoolean();
        }

        warn(key, "expected true or false; using " + fallback);
        return fallback;
    }

    public double number(CreationSettings.Range range) {

        var value = values.get(range.key());
        if (value == null) {
            return range.defaultValue();
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            double number = value.getAsDouble();
            if (range.accepts(number)) {
                return number;
            }
        }

        warn(range.key(), "expected a finite number between " + range.minimum() + " and " + range.maximum()
            + "; using " + range.defaultValue());
        return range.defaultValue();
    }

    public String string(String key, String fallback) {

        var value = values.get(key);
        if (value == null) {
            return fallback;
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return value.getAsString();
        }

        warn(key, "expected a string; using " + fallback);
        return fallback;
    }

    public Set<String> strings(String key) {

        var value = values.get(key);
        var result = new LinkedHashSet<String>();
        if (value == null) {
            return Set.of();
        }

        if (!value.isJsonArray()) {
            warn(key, "expected a list of biome IDs; ignoring this list");
            return Set.of();
        }

        int index = 0;
        for (var item : value.getAsJsonArray()) {
            if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                result.add(item.getAsString());
            }
            else {
                warn(key + "[" + index + "]", "expected a biome ID string; ignoring entry");
            }

            index++;
        }

        return Set.copyOf(result);
    }

    JsonObject object() {

        return values.deepCopy();
    }

    public <T> SettingsLoad<T> result(T settings) {

        return new SettingsLoad<>(settings, warnings, written);
    }

    private String qualified(String key) {

        return prefix + key;
    }

    void warn(String key, String message) {

        warnings.add(file + ": " + qualified(key) + ": " + message);
    }
}
