package com.whichonespink.rtg.config;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.ColourOverrides.GrassOverride;
import com.whichonespink.rtg.biome.colour.ColourOverrides.Scope;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.biome.colour.GrassVariation;
import com.whichonespink.rtg.config.file.Json5ConfigFile;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Loads colour preferences and decodes global, mod and biome scopes into ColourOverrides.
 *
 * <p>Client files gain entries for discovered biomes while retaining entries for unavailable ones. Server
 * overrides are seeded when first created, then stay sparse so deleted overrides remain absent.
 *
 * <p>Invalid preferences produce warnings and inherit in memory. Their original text remains available for
 * correction. This class validates stored choices, while the colour runtime resolves their effective colours.
 */
public final class ColourSettings {

    private static final Json5Document EMPTY = ConfigValues.defaults("{global: {}, namespaces: {}, biomes: {}}");
    private static final Map<String, String> HELP = Map.of("colours", """
        Biome colours: explicit local preferences override the server palette.
        Within each layer: biomes, then namespaces, then global.
        Replace INHERIT with '#RRGGBB' to change a colour; INHERIT follows the normal palette.
        Biomes are listed by namespace and ID when you join a world. Newly discovered biomes are added.
        Missing colour fields are restored as INHERIT. Existing values and personal comments are kept.
        Entries for unavailable biomes are retained for other worlds or future use.
        Colours: water, grass, foliage, dry_foliage, sky, fog, water_fog.
        Use '#RRGGBB', NATIVE, or GLOBAL; water also supports STANDARD_WATER.
        GLOBAL uses the global colour. STANDARD_WATER uses it only for native #3F76E4 water.
        Global properties accept '#RRGGBB', NATIVE or INHERIT.
        Example: biomes: { 'minecraft:plains': { water: '#13234B' } }
        Namespace example: namespaces: { biomesoplenty: { water: STANDARD_WATER } }
        Advanced, optional: add this inside a biome entry to customise grass variation.
        Omitted grass properties inherit. This example is commented guidance, not an active override:
        grass_variation: {
            enabled: true,
            colour: '#A0AD57',
            strength: 0.35,      // Tint strength, 0 to 1.
            scale: 64,           // Pattern size, 4 to 512; larger gives broader patches.
            balance: 0.5,        // Pattern coverage balance, 0 to 1.
            softness: 0.5,       // Transition softness, 0.02 to 1.
            irregularity: 0.5,   // Pattern irregularity, 0 to 1.
            pattern_seed: 0,     // Whole number; changes the pattern arrangement.
        },
        Grass properties inherit individually: enabled, colour, strength [0,1], scale [4,512],
        balance [0,1], softness [0.02,1], irregularity [0,1], pattern_seed [signed 64-bit integer].
        Reload local colours with /rtg colours reload, or restart the client. Restart dedicated servers.
        Server biome colours also reach clients without RTG. Grass variation requires client-side RTG.
        A dedicated server seeds its first file from the authored palette. Removing entries restores
        inheritance; later loads do not reinsert them. Unknown entries and personal comments are retained.
        """);

    private ColourSettings() {

    }

    public static SettingsLoad<ColourOverrides> loadClient(Path path) {

        return loadClient(path, List.of());
    }

    public static SettingsLoad<ColourOverrides> loadClient(Path path, Iterable<String> biomeIds) {

        var template = clientTemplate(biomeIds);
        return load(path, template, template);
    }

    private static Json5Document clientTemplate(Iterable<String> biomeIds) {

        var root = EMPTY.values();
        root.add("global", inheritedColours());
        var namespaces = root.getAsJsonObject("namespaces");
        var biomes = root.getAsJsonObject("biomes");
        var sorted = new TreeSet<String>();
        for (String id : biomeIds) {
            sorted.add(id);
        }

        for (String id : sorted) {
            String namespace = id.substring(0, id.indexOf(':'));
            if (!namespaces.has(namespace)) {
                namespaces.add(namespace, inheritedColours());
            }

            biomes.add(id, inheritedColours());
        }

        return ConfigValues.defaults(new GsonBuilder().setPrettyPrinting().create().toJson(root));
    }

    private static JsonObject inheritedColours() {

        var colours = new JsonObject();
        for (var field : BiomeColourSettings.Field.values()) {
            colours.addProperty(field.key(), "INHERIT");
        }

        return colours;
    }

    public static SettingsLoad<ColourOverrides> loadServer(Path path, BiomeColourSettings authored) {

        return load(path, ConfigValues.defaults(new GsonBuilder().setPrettyPrinting().create().toJson(seed(authored))));
    }

    private static SettingsLoad<ColourOverrides> load(Path path, Json5Document initial) {

        return load(path, initial, EMPTY);
    }

    private static SettingsLoad<ColourOverrides> load(Path path, Json5Document initial, Json5Document defaults) {

        var loaded = Json5ConfigFile.load(path, initial, defaults, HELP);
        var warnings = new ArrayList<>(loaded.warnings());
        Path legacy = path.resolveSibling("biome-colours.json");
        if (Files.exists(legacy)) {
            warnings.add(legacy + ": legacy config is ignored; RTG reads " + path);
        }

        var settings = decode(loaded.document().values(), path.toString(), warnings);
        return new SettingsLoad<>(settings, warnings, loaded.written());
    }

    public static ColourOverrides decode(JsonObject root, String source, List<String> warnings) {

        return new ColourOverrides(scope(object(root, "global", source, warnings), source + ".global", true, warnings),
            scopes(object(root, "namespaces", source, warnings), source + ".namespaces", true, warnings),
            scopes(object(root, "biomes", source, warnings), source + ".biomes", false, warnings));
    }

    private static Map<String, Scope> scopes(JsonObject entries, String source, boolean namespace,
                                             List<String> warnings) {

        var result = new TreeMap<String, Scope>();
        String pattern = namespace ? "[a-z0-9_.-]+" : "[a-z0-9_.-]+:[a-z0-9_/.-]+";
        for (var entry : entries.entrySet()) {
            if (!entry.getKey().matches(pattern)) {
                warn(warnings, source + "." + entry.getKey(), "invalid scope identifier");
                continue;
            }

            var value = object(entries, entry.getKey(), source, warnings);
            result.put(entry.getKey(), scope(value, source + "." + entry.getKey(), false, warnings));
        }

        return result;
    }

    private static Scope scope(JsonObject values, String source, boolean global, List<String> warnings) {

        var colours = new TreeMap<String, String>();
        for (var field : BiomeColourSettings.Field.values()) {
            JsonElement value = values.get(field.key());
            if (value == null) {
                continue;
            }

            String rule = string(value);
            if (rule != null) {
                rule = rule.toUpperCase(Locale.ROOT);
                if (rule.equals("INHERIT")) {
                    continue;
                }

                if (rule.matches("#[0-9A-F]{6}") || rule.equals("NATIVE")
                    || (!global && rule.equals("GLOBAL"))
                    || (!global && field == BiomeColourSettings.Field.WATER && rule.equals("STANDARD_WATER"))) {
                    colours.put(field.key(), rule);
                    continue;
                }
            }

            warn(warnings, source + "." + field.key(), "expected #RRGGBB or a supported colour policy");
        }

        return new Scope(colours, grass(object(values, "grass_variation", source, warnings),
            source + ".grass_variation", warnings));
    }

    private static GrassOverride grass(JsonObject values, String source, List<String> warnings) {

        Boolean enabled = null;
        var value = values.get("enabled");
        if (value != null) {
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()) {
                enabled = value.getAsBoolean();
            }
            else {
                warn(warnings, source + ".enabled", "expected true or false");
            }
        }

        String colour = null;
        value = values.get("colour");
        if (value != null) {
            colour = string(value);
            if (colour == null || !colour.matches("#[0-9a-fA-F]{6}")) {
                warn(warnings, source + ".colour", "expected #RRGGBB");
                colour = null;
            }
        }

        Long seed = null;
        value = values.get("pattern_seed");
        if (value != null) {
            try {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                    throw new NumberFormatException("Not a number");
                }

                seed = new BigDecimal(value.getAsString()).longValueExact();
            }
            catch (NumberFormatException | ArithmeticException exception) {
                warn(warnings, source + ".pattern_seed", "expected a signed 64-bit integer");
            }
        }

        return new GrassOverride(enabled, colour,
            number(values, "strength", 0, 1, source, warnings),
            number(values, "scale", 4, 512, source, warnings),
            number(values, "balance", 0, 1, source, warnings),
            number(values, "softness", .02, 1, source, warnings),
            number(values, "irregularity", 0, 1, source, warnings), seed);
    }

    private static Double number(JsonObject values, String key, double minimum, double maximum,
                                 String source, List<String> warnings) {

        var value = values.get(key);
        if (value == null) {
            return null;
        }

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            double number = value.getAsDouble();
            if (Double.isFinite(number) && number >= minimum && number <= maximum) {
                return number;
            }
        }

        warn(warnings, source + "." + key, "expected a finite number from " + minimum + " to " + maximum);
        return null;
    }

    private static String string(JsonElement value) {

        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            return value.getAsString();
        }

        return null;
    }

    private static JsonObject object(JsonObject parent, String key, String source, List<String> warnings) {

        var value = parent.get(key);
        if (value == null) {
            return new JsonObject();
        }

        if (value.isJsonObject()) {
            return value.getAsJsonObject();
        }

        warn(warnings, source + "." + key, "expected an object");
        return new JsonObject();
    }

    private static void warn(List<String> warnings, String key, String reason) {

        warnings.add(key + ": " + reason + "; inheriting instead");
    }

    private static JsonObject seed(BiomeColourSettings authored) {

        var root = new JsonObject();
        root.add("global", colours(authored.global()));
        var namespaces = new JsonObject();
        for (var entry : authored.namespaces().entrySet()) {
            namespaces.add(entry.getKey(), colours(entry.getValue()));
        }

        root.add("namespaces", namespaces);
        var biomes = new JsonObject();
        for (var entry : authored.biomes().entrySet()) {
            biomes.add(entry.getKey(), colours(entry.getValue()));
        }

        for (var entry : authored.grassVariation().biomes().entrySet()) {
            var scope = biomes.getAsJsonObject(entry.getKey());
            if (scope == null) {
                scope = new JsonObject();
                biomes.add(entry.getKey(), scope);
            }

            scope.add("grass_variation", grass(entry.getValue()));
        }

        root.add("biomes", biomes);
        return root;
    }

    private static JsonObject colours(Map<String, String> values) {

        var result = new JsonObject();
        for (var entry : values.entrySet()) {
            result.addProperty(entry.getKey(), entry.getValue());
        }

        return result;
    }

    private static JsonObject grass(GrassVariation value) {

        var result = new JsonObject();
        result.addProperty("enabled", value.enabled());
        result.addProperty("colour", value.colour());
        result.addProperty("strength", value.strength());
        result.addProperty("scale", value.scale());
        result.addProperty("balance", value.balance());
        result.addProperty("softness", value.softness());
        result.addProperty("irregularity", value.irregularity());
        result.addProperty("pattern_seed", value.patternSeed());
        return result;
    }
}
