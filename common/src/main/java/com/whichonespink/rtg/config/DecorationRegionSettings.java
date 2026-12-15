package com.whichonespink.rtg.config;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.decoration.region.RegionGeometry;

/**
 * Player distribution choices, independent of authored variant recipes and weights.
 */
public record DecorationRegionSettings(double size, double blending, Map<String, Override> biomes) {

    public static final CreationSettings.Range SIZE = new CreationSettings.Range("size", 1, .125, 16);
    public static final CreationSettings.Range BLENDING = new CreationSettings.Range("blending", .2, 0,
        RegionGeometry.MAX_BLENDING);
    public static final double BASE_SIZE = 1024;

    public DecorationRegionSettings {

        require(SIZE, size);
        require(BLENDING, blending);
        biomes = biomes == null ? Map.of() : Map.copyOf(biomes);
        if (biomes.size() > 4096) {
            throw new IllegalArgumentException("Maximum 4096 biome overrides");
        }

        for (String id : biomes.keySet()) {
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) {
                throw new IllegalArgumentException("Invalid biome ID " + id);
            }
        }
    }

    public static DecorationRegionSettings defaults() {

        return new DecorationRegionSettings(SIZE.defaultValue(), BLENDING.defaultValue(), Map.of());
    }

    public RegionGeometry geometry(String biome, double biomeRegionSize) {

        require(CreationSettings.BIOME_REGION_SIZE, biomeRegionSize);
        Override local = biomes.get(biome);
        double effectiveSize = size;
        double effectiveBlending = blending;
        if (local != null) {
            if (local.size() != null) {
                effectiveSize = local.size();
            }

            if (local.blending() != null) {
                effectiveBlending = local.blending();
            }
        }

        return new RegionGeometry(BASE_SIZE * biomeRegionSize * effectiveSize, effectiveBlending);
    }

    public DecorationRegionSettings with(String biome, Override value) {

        var changed = new TreeMap<>(biomes);
        if (value == null || (value.size() == null && value.blending() == null)) {
            changed.remove(biome);
        }
        else {
            changed.put(biome, value);
        }

        return new DecorationRegionSettings(size, blending, changed);
    }

    public JsonObject toJson() {

        var result = new JsonObject();
        result.addProperty("size", size);
        result.addProperty("blending", blending);
        var overrides = new JsonObject();
        for (var entry : new TreeMap<>(biomes).entrySet()) {
            var value = new JsonObject();
            if (entry.getValue().size() != null) {
                value.addProperty("size", entry.getValue().size());
            }

            if (entry.getValue().blending() != null) {
                value.addProperty("blending", entry.getValue().blending());
            }

            overrides.add(entry.getKey(), value);
        }

        result.add("biomes", overrides);
        return result;
    }

    public static DecorationRegionSettings fromJson(JsonObject values) throws IOException {

        try {
            var overrides = new TreeMap<String, Override>();
            if (values.has("biomes")) {
                for (var entry : values.getAsJsonObject("biomes").entrySet()) {
                    JsonObject local = entry.getValue().getAsJsonObject();
                    overrides.put(entry.getKey(), new Override(number(local, SIZE, null),
                        number(local, BLENDING, null)));
                }
            }

            return new DecorationRegionSettings(number(values, SIZE, SIZE.defaultValue()),
                number(values, BLENDING, BLENDING.defaultValue()), overrides);
        }
        catch (RuntimeException exception) {
            throw new IOException("Invalid regional_decoration settings: " + exception.getMessage(), exception);
        }
    }

    public static DecorationRegionSettings read(ConfigValues values) {

        var overrides = new TreeMap<String, Override>();
        ConfigValues local = values.section("biomes");
        for (var entry : local.object().entrySet()) {
            try {
                JsonObject object = entry.getValue().getAsJsonObject();
                var override = new Override(number(object, SIZE, null), number(object, BLENDING, null));
                // Validate the key without allowing one malformed entry to erase its neighbours.
                new DecorationRegionSettings(1, .2, Map.of(entry.getKey(), override));
                if (overrides.size() >= 4096) {
                    local.warn(entry.getKey(), "maximum 4096 overrides; ignoring entry");
                    continue;
                }

                overrides.put(entry.getKey(), override);
            }
            catch (RuntimeException exception) {
                local.warn(entry.getKey(), "invalid biome override; inheriting global settings");
            }
        }

        return new DecorationRegionSettings(values.number(SIZE), values.number(BLENDING), overrides);
    }

    private static Double number(JsonObject values, CreationSettings.Range range, Double fallback) {

        if (!values.has(range.key())) {
            return fallback;
        }

        var value = values.get(range.key());
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Expected a number for " + range.key());
        }

        double number = value.getAsDouble();
        require(range, number);
        return number;
    }

    private static void require(CreationSettings.Range range, double value) {

        if (!range.accepts(value)) {
            throw new IllegalArgumentException(range.key() + " must be between " + range.minimum()
                + " and " + range.maximum());
        }
    }

    public record Override(Double size, Double blending) {

        public Override {

            if (size != null) {
                require(SIZE, size);
            }

            if (blending != null) {
                require(BLENDING, blending);
            }
        }
    }
}
