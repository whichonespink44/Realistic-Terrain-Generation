package com.whichonespink.rtg.biome.colour;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;


/**
 * Stores the authored baseline palette and per-biome grass variation settings.
 *
 * <p>Colour rules resolve through biome and mod scopes before falling back to shared defaults. Vanilla biomes
 * follow the global palette. Other mods keep native colours unless their water uses the standard blue, which
 * can follow the global water colour. A resolved null colour means the caller should keep the native value.
 *
 * <p>Construction validates and copies the maps. ColourPalette adds server and local preferences above this
 * baseline, so this class doesn't decide which of those layers takes precedence.
 */
public record BiomeColourSettings(Map<String, String> global, Map<String, Map<String, String>> biomes,
                                  GrassColourBook grassVariation, Map<String, Map<String, String>> namespaces) {

    public static final int STANDARD_WATER = 0x3F76E4;

    public enum Mode {

        INHERIT("Inherit"), NATIVE("Native biome"), GLOBAL("RTG global"),
        STANDARD_WATER("Global for standard water"), CUSTOM("Custom");

        public final String label;

        Mode(String label) {

            this.label = label;
        }
    }

    public enum Field {

        WATER("Water"), GRASS("Grass"), FOLIAGE("Foliage"), DRY_FOLIAGE("Dry foliage"),
        SKY("Sky"), FOG("Fog"), WATER_FOG("Underwater fog");

        public final String label;

        Field(String label) {

            this.label = label;
        }

        public String key() {

            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Resolved(Integer rgb, String source) {

        public Integer argb() {

            return rgb == null ? null : 0xFF000000 | rgb;
        }
    }

    public BiomeColourSettings(Map<String, String> global, Map<String, Map<String, String>> biomes) {

        this(global, biomes, null, null);
    }

    public BiomeColourSettings(Map<String, String> global, Map<String, Map<String, String>> biomes,
                               GrassColourBook grassVariation) {

        this(global, biomes, grassVariation, null);
    }

    public BiomeColourSettings {

        grassVariation = grassVariation == null ? GrassColourBook.empty() : grassVariation;
        global = clean(global == null ? Map.of("water", "#13234B") : global, false);
        biomes = cleanScopes(biomes, false);
        namespaces = cleanScopes(namespaces, true);
    }

    private static Map<String, Map<String, String>> cleanScopes(Map<String, Map<String, String>> input,
                                                                boolean namespace) {

        var result = new TreeMap<String, Map<String, String>>();
        if (input != null) {
            for (var entry : input.entrySet()) {
                String pattern = namespace ? "[a-z0-9_.-]+" : "[a-z0-9_.-]+:[a-z0-9_/.-]+";
                if (!entry.getKey().matches(pattern)) {
                    throw new IllegalArgumentException("Invalid colour scope: " + entry.getKey());
                }

                var palette = clean(entry.getValue(), true);
                if (!palette.isEmpty()) {
                    result.put(entry.getKey(), palette);
                }
            }
        }

        return Collections.unmodifiableMap(result);
    }

    private static Map<String, String> clean(Map<String, String> input, boolean policies) {

        var result = new TreeMap<String, String>();
        if (input != null) {
            for (var entry : input.entrySet()) {
                Field field = Field.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
                String value = entry.getValue();
                if (value != null && value.matches("#[0-9a-fA-F]{6}")) {
                    result.put(field.key(), value.toUpperCase(Locale.ROOT));
                    continue;
                }

                Mode mode = value == null ? Mode.INHERIT : Mode.valueOf(value.toUpperCase(Locale.ROOT));
                if (!policies || mode == Mode.CUSTOM || (mode == Mode.STANDARD_WATER && field != Field.WATER)) {
                    throw new IllegalArgumentException("Invalid colour policy for " + field);
                }

                if (mode != Mode.INHERIT) {
                    result.put(field.key(), mode.name());
                }
            }
        }

        return Collections.unmodifiableMap(result);
    }

    public static BiomeColourSettings defaults() {

        return new BiomeColourSettings(null, null);
    }

    public BiomeColourSettings grassVariation(GrassColourBook value) {

        return new BiomeColourSettings(global, biomes, value, namespaces);
    }

    // A namespace scope is represented by its resource-location wildcard in the editor.
    public String rule(String scope, Field field) {

        if (scope == null) {
            return global.get(field.key());
        }

        if (scope.endsWith(":*")) {
            return namespaces.getOrDefault(scope.substring(0, scope.length() - 2), Map.of()).get(field.key());
        }

        return biomes.getOrDefault(scope, Map.of()).get(field.key());
    }

    public String own(String scope, Field field) {

        String value = rule(scope, field);
        return value != null && value.startsWith("#") ? value : null;
    }

    public Mode mode(String scope, Field field) {

        String value = rule(scope, field);
        if (value == null) {
            return Mode.INHERIT;
        }

        return value.startsWith("#") ? Mode.CUSTOM : Mode.valueOf(value);
    }

    public Resolved resolve(String biome, Field field, int nativeWater) {

        String value = rule(biome, field);
        String source = "Biome override";
        if (biome == null) {
            source = "RTG global";
        }
        else if (biome.endsWith(":*")) {
            source = biome.substring(0, biome.length() - 2) + " defaults";
        }

        String namespace = biome == null ? "minecraft" : biome.split(":", 2)[0];
        if (value == null && biome != null) {
            value = rule(namespace + ":*", field);
            source = namespace + " defaults";
        }

        if (value == null) {

            // Vanilla biomes follow global defaults. Mod colours stay native except standard blue water.
            if (namespace.equals("minecraft")) {
                value = Mode.GLOBAL.name();
            }
            else {
                value = field == Field.WATER ? Mode.STANDARD_WATER.name() : Mode.NATIVE.name();
            }

            source = "Shared defaults";
        }

        if (value.startsWith("#")) {
            return new Resolved(Integer.parseInt(value.substring(1), 16), source);
        }

        Mode mode = Mode.valueOf(value);
        if (mode == Mode.NATIVE || (mode == Mode.STANDARD_WATER && (nativeWater & 0xffffff) != STANDARD_WATER)) {
            return new Resolved(null, source + " / Native " + namespace);
        }

        String colour = global.get(field.key());
        if (colour == null) {
            return new Resolved(null, source + " / Global inherits native");
        }

        return new Resolved(Integer.parseInt(colour.substring(1), 16), source + " / RTG global");
    }

    public String effective(String biome, Field field) {

        Integer value = resolve(biome, field, -1).rgb();
        return value == null ? null : String.format(Locale.ROOT, "#%06X", value);
    }

    public Integer rgb(String biome, Field field) {

        return resolve(biome, field, -1).rgb();
    }

    public Integer argb(String biome, Field field) {

        return resolve(biome, field, -1).argb();
    }

    public BiomeColourSettings with(String scope, Field field, String value) {

        var palette = new TreeMap<String, String>();
        boolean namespace = scope != null && scope.endsWith(":*");
        String key = namespace ? scope.substring(0, scope.length() - 2) : scope;
        if (scope == null) {
            palette.putAll(global);
        }
        else {
            palette.putAll((namespace ? namespaces : biomes).getOrDefault(key, Map.of()));
        }

        if (value == null || value.equals(Mode.INHERIT.name())) {
            palette.remove(field.key());
        }
        else {
            palette.put(field.key(), value);
        }

        if (scope == null) {
            return new BiomeColourSettings(palette, biomes, grassVariation, namespaces);
        }

        var copy = new TreeMap<>(namespace ? namespaces : biomes);
        copy.put(key, palette);
        if (namespace) {
            return new BiomeColourSettings(global, biomes, grassVariation, copy);
        }

        return new BiomeColourSettings(global, copy, grassVariation, namespaces);
    }
}
