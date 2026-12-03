package com.whichonespink.rtg.biome.colour;

import java.util.Map;


/**
 * Holds explicit colour and grass preferences for one layer of the palette.
 *
 * <p>Colour rules prefer biome overrides, then mod defaults, then global defaults. Missing properties inherit
 * from the layer below. Grass settings merge property by property in the opposite traversal order, allowing
 * a biome to override one control while retaining the rest.
 *
 * <p>ColourSettings validates and decodes these preferences. ColourPalette combines the local and server
 * layers with the authored baseline.
 */
public record ColourOverrides(Scope global, Map<String, Scope> namespaces, Map<String, Scope> biomes) {

    public ColourOverrides {

        namespaces = Map.copyOf(namespaces);
        biomes = Map.copyOf(biomes);
    }

    public static ColourOverrides empty() {

        return new ColourOverrides(Scope.empty(), Map.of(), Map.of());
    }

    public String rule(String biome, BiomeColourSettings.Field field) {

        String value = biomes.getOrDefault(biome, Scope.empty()).colours().get(field.key());
        if (value == null) {
            value = namespace(biome).colours().get(field.key());
        }

        if (value == null) {
            value = global.colours().get(field.key());
        }

        return value;
    }

    public String source(String biome, BiomeColourSettings.Field field) {

        if (biomes.getOrDefault(biome, Scope.empty()).colours().containsKey(field.key())) {
            return "Biome overrides / " + biome;
        }

        if (namespace(biome).colours().containsKey(field.key())) {
            return "Mod defaults / " + biome.substring(0, biome.indexOf(':'));
        }

        return "Global defaults";
    }

    public GrassVariation grass(String biome, GrassVariation inherited) {

        var result = global.grass().apply(inherited);
        result = namespace(biome).grass().apply(result);
        return biomes.getOrDefault(biome, Scope.empty()).grass().apply(result);
    }

    private Scope namespace(String biome) {

        int separator = biome.indexOf(':');
        String namespace = separator < 0 ? "minecraft" : biome.substring(0, separator);
        return namespaces.getOrDefault(namespace, Scope.empty());
    }

    public record Scope(Map<String, String> colours, GrassOverride grass) {

        private static final Scope EMPTY = new Scope(Map.of(), GrassOverride.empty());

        public Scope {

            colours = Map.copyOf(colours);
        }

        public static Scope empty() {

            return EMPTY;
        }
    }

    public record GrassOverride(Boolean enabled, String colour, Double strength, Double scale, Double balance,
                                Double softness, Double irregularity, Long patternSeed) {

        public static GrassOverride empty() {

            return new GrassOverride(null, null, null, null, null, null, null, null);
        }

        public GrassVariation apply(GrassVariation inherited) {

            return new GrassVariation(
                enabled == null ? inherited.enabled() : enabled,
                colour == null ? inherited.colour() : colour,
                strength == null ? inherited.strength() : strength,
                scale == null ? inherited.scale() : scale,
                balance == null ? inherited.balance() : balance,
                softness == null ? inherited.softness() : softness,
                irregularity == null ? inherited.irregularity() : irregularity,
                patternSeed == null ? inherited.patternSeed() : patternSeed);
        }
    }
}
