package com.whichonespink.rtg.surface;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.RegionalSurfaces.Treatment;

/**
 * Saved choices are independent of their switches. Only complete collections can be replaced.
 */
public record SurfaceOverride(Map<String, Choice> settings, Boolean inherit) {

    private static final Set<String> FIELDS = Set.of(
        "base.top", "base.filler", "base.depth", "base.mixesOnly", "mixes",
        "features.cover.enabled", "features.cover.threshold", "features.cover.variation",
        "features.cover.heights.relativeToSea", "features.cover.heights.minimum", "features.cover.heights.maximum",
        "features.strata", "features.treatment.mode", "features.treatment.rockFirst",
        "features.treatment.rock.enabled", "features.treatment.rock.base", "features.treatment.rock.depth",
        "features.treatment.rock.mixes", "features.treatment.rock.dark",
        "features.treatment.underwater.reach", "features.treatment.underwater.mixes",
        "features.treatment.underwater.filler", "features.treatment.underwater.terrestrialFirst",
        "features.treatment.snow.climate", "features.treatment.snow.relative", "features.treatment.snow.height",
        "features.treatment.snow.variation", "features.treatment.snow.scale", "features.treatment.snow.coverage",
        "features.treatment.snow.patchScale", "features.treatment.snow.detailScale",
        "features.treatment.snow.detailStrength", "features.treatment.snow.terrain",
        "features.treatment.snow.line.enabled", "features.treatment.snow.line.coldSnowline",
        "features.treatment.snow.line.warmSnowline", "features.treatment.snow.line.coldTemperature",
        "features.treatment.snow.line.warmTemperature", "features.treatment.snow.line.maximumSlope",
        "features.treatment.snow.line.edgeVariation", "features.treatment.snow.line.depth",
        "initialSnow.mode", "initialSnow.blocks");

    public record Choice(boolean active, JsonElement value) {

        public Choice {

            if (value == null || value.isJsonNull()) {
                throw new IllegalArgumentException("Missing saved surface value");
            }

            value = value.deepCopy();
        }

        @Override
        public JsonElement value() {

            return value.deepCopy();
        }
    }

    public SurfaceOverride(Map<String, Choice> settings) {

        this(settings, null);
    }

    public SurfaceOverride {

        settings = Map.copyOf(settings);
        for (String field : settings.keySet()) {
            check(field);
        }
    }

    public static SurfaceOverride empty() {

        return new SurfaceOverride(Map.of());
    }

    public boolean isEmpty() {

        return settings.isEmpty();
    }

    private static void check(String field) {

        if (!FIELDS.contains(field)) {
            throw new IllegalArgumentException("Unknown regional surface field " + field);
        }
    }

    public SurfaceOverride with(String field, Object value) {

        return replace(field, new Choice(true, RecipeBook.GSON.toJsonTree(Objects.requireNonNull(value))));
    }

    public SurfaceOverride active(String field, boolean enabled, Treatment base) {

        check(field);
        Choice saved = settings.get(field);
        if (saved == null) {
            return enabled ? reset(field, base) : this;
        }

        return replace(field, new Choice(enabled, saved.value()));
    }

    public SurfaceOverride reset(String field, Treatment base) {

        check(field);
        Choice saved = settings.get(field);
        var source = document(base);
        if (angle(field)) {
            source.getAsJsonObject("features").add("cover",
                RecipeBook.GSON.toJsonTree(base.features().cover().angular()));
        }

        var value = parent(source, field).get(key(field));
        return replace(field, new Choice(saved == null || saved.active(), value));
    }

    public SurfaceOverride clear(String field) {

        var copy = new TreeMap<>(settings);
        copy.remove(field);
        return new SurfaceOverride(copy, inherit);
    }

    private SurfaceOverride replace(String field, Choice choice) {

        var copy = new TreeMap<>(settings);
        copy.put(field, choice);
        return new SurfaceOverride(copy, inherit);
    }

    private static JsonObject parent(JsonObject root, String field) {

        int index = 0;
        int end = field.indexOf('.');
        while (end >= 0) {
            root = root.getAsJsonObject(field.substring(index, end));
            index = end + 1;
            end = field.indexOf('.', index);
        }

        return root;
    }

    private static String key(String field) {

        return field.substring(field.lastIndexOf('.') + 1);
    }

    // Materialise optional defaults so every field can be copied even when absent in the pack.
    static JsonObject document(Treatment base) {

        var root = RecipeBook.GSON.toJsonTree(base).getAsJsonObject();
        root.getAsJsonObject("base").addProperty("mixesOnly", base.base().requiresMix());
        var features = root.getAsJsonObject("features");
        var treatment = features.getAsJsonObject("treatment");
        var rock = treatment.getAsJsonObject("rock");
        if (!rock.has("dark")) {
            rock.add("dark", new JsonObject());
        }

        treatment.add("underwater", RecipeBook.GSON.toJsonTree(base.features().treatment().shallows()));
        return root;
    }

    private static boolean angle(String field) {

        return field.equals("features.cover.threshold") || field.equals("features.cover.variation");
    }

    public boolean paused() {

        return Boolean.TRUE.equals(inherit);
    }

    public SurfaceOverride paused(boolean value) {

        return new SurfaceOverride(settings, value ? Boolean.TRUE : null);
    }

    public static Map<String, JsonElement> values(Treatment treatment) {

        var source = document(treatment);
        source.getAsJsonObject("features").add("cover",
            RecipeBook.GSON.toJsonTree(treatment.features().cover().angular()));
        var values = new TreeMap<String, JsonElement>();
        for (String field : FIELDS) {
            values.put(field, parent(source, field).get(key(field)));
        }

        return values;
    }

    public Treatment resolve(Treatment base) {

        if (paused()) {
            return base;
        }

        JsonObject root = null;
        var cover = base.features().cover();
        for (var entry : settings.entrySet()) {
            if (!entry.getValue().active()) {
                continue;
            }

            if (root == null) {
                root = document(base);
            }

            String field = entry.getKey();
            var target = parent(root, field);
            if (angle(field) && !Boolean.TRUE.equals(cover.degrees())) {
                // Legacy rise/run pairs must be converted together when editing either angle.
                var angular = cover.angular();
                double original = field.endsWith(".threshold") ? angular.threshold() : angular.variation();
                if (entry.getValue().value().equals(RecipeBook.GSON.toJsonTree(original))) {
                    continue;
                }

                target.addProperty("degrees", true);
                target.addProperty("threshold", angular.threshold());
                target.addProperty("variation", angular.variation());
                cover = angular;
            }

            target.add(key(field), entry.getValue().value());
        }

        if (root == null) {
            return base;
        }

        var result = RecipeBook.GSON.fromJson(root, Treatment.class);
        var normalized = document(result);
        if (!Boolean.TRUE.equals(cover.degrees())) {
            normalized.getAsJsonObject("features").add("cover",
                RecipeBook.GSON.toJsonTree(result.features().cover().angular()));
        }

        for (var entry : settings.entrySet()) {
            String field = entry.getKey();
            if (entry.getValue().active()) {
                validate(entry.getValue().value(), parent(normalized, field).get(key(field)), field);
            }
        }

        return result;
    }

    private static void validate(JsonElement input, JsonElement actual, String field) {

        if (input.isJsonObject() && actual != null && actual.isJsonObject()) {
            for (var entry : input.getAsJsonObject().entrySet()) {
                validate(entry.getValue(), actual.getAsJsonObject().get(entry.getKey()), field + "." + entry.getKey());
            }

            return;
        }

        if (input.isJsonArray() && actual != null && actual.isJsonArray()
            && input.getAsJsonArray().size() == actual.getAsJsonArray().size()) {
            for (int i = 0; i < input.getAsJsonArray().size(); i++) {
                validate(input.getAsJsonArray().get(i), actual.getAsJsonArray().get(i), field);
            }

            return;
        }

        if (input.isJsonNull() || !input.equals(actual)) {
            throw new IllegalArgumentException("Invalid regional surface value for " + field);
        }
    }
}
