package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.biome.colour.ColourOverrides;
import com.whichonespink.rtg.biome.colour.ColourPalette;
import com.whichonespink.rtg.biome.colour.GrassColourBook;
import com.whichonespink.rtg.biome.colour.GrassVariation;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks colour-layer precedence and colour settings file lifecycle.
 *
 * <p>Assertions cover global, mod and biome overrides, native-colour rules, standard-water handling
 * and grass variation. File fixtures check validation, authored server defaults and preservation
 * of existing text. Resolution is tested with supplied native colours rather than rendered biomes.</p>
 */
public final class ColourSettingsTest {

    private static final String BIOME = "biomesoplenty:marsh";

    private ColourSettingsTest() {

    }

    public static void run(Path directory) throws IOException {

        precedence();
        grassProperties();
        invalidPreferences(directory);
        lifecycle(directory);
        populatedTemplate(directory);
    }

    private static void precedence() throws IOException {

        var baseline = new BiomeColourSettings(Map.of("water", "#112233"), Map.of(BIOME, Map.of("water", "#223344")));
        var server = read("{global:{water:'#334455'},namespaces:{biomesoplenty:{water:'#445566'}},"
            + "biomes:{'biomesoplenty:marsh':{water:'#556677'}}}");
        var empty = ColourOverrides.empty();
        check(water(new ColourPalette(baseline, empty, empty), BIOME, 0) == 0x223344, "Empty layers inherit");
        check(water(new ColourPalette(baseline, server, empty), BIOME, 0) == 0x556677, "Server biome");
        check(water(new ColourPalette(baseline, server, empty), "biomesoplenty:bog", 0) == 0x445566,
            "Server namespace");
        check(water(new ColourPalette(baseline, server, empty), "minecraft:plains", 0) == 0x334455,
            "Server global");
        var local = read("{global:{water:'#667788'}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == 0x667788,
            "Local global beats server biome");
        local = read("{global:{water:'#667788'},namespaces:{biomesoplenty:{water:'#778899'}},"
            + "biomes:{'biomesoplenty:marsh':{water:'#8899aa'}}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == 0x8899AA, "Local biome");
        check(water(new ColourPalette(baseline, server, local), "biomesoplenty:bog", 0) == 0x778899,
            "Local namespace");
        local = read("{global:{water:'#667788'},biomes:{'biomesoplenty:marsh':{water:'NATIVE'}}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == null, "Native stops inheritance");
        local = read("{biomes:{'biomesoplenty:marsh':{water:'GLOBAL'}}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == 0x334455,
            "Explicit global skips server biome");
        local = read("{biomes:{'biomesoplenty:marsh':{water:'STANDARD_WATER'}}}");
        var palette = new ColourPalette(baseline, server, local);
        check(water(palette, BIOME, 0xFF3F76E4) == 0x334455, "Standard water includes ARGB");
        check(water(palette, BIOME, 0x123456) == null, "Custom native water preserved");
        local = read("{global:{water:'NATIVE'}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == null, "Global native");
        local = read("{global:{water:'#667788'},biomes:{'biomesoplenty:marsh':{water:'INHERIT'}}}");
        check(water(new ColourPalette(baseline, server, local), BIOME, 0) == 0x667788,
            "Inherit falls through local scopes");
        for (var field : BiomeColourSettings.Field.values()) {
            local = read("{global:{" + field.key() + ":'#abcdef'}}");
            check(new ColourPalette(baseline, server, local).resolve(BIOME, field, 0).rgb() == 0xABCDEF,
                "All colour channels: " + field);
        }
    }

    private static void grassProperties() throws IOException {

        var authored = new GrassVariation(true, "#102030", .4, 80, .6, .7, .2, 42L);
        var baseline = new BiomeColourSettings(Map.of(), Map.of(), new GrassColourBook(Map.of(BIOME, authored)));
        var server = read("{biomes:{'biomesoplenty:marsh':{grass_variation:{colour:'#405060',strength:.8}}}}");
        var local = read("{global:{grass_variation:{strength:0}},namespaces:{biomesoplenty:{"
            + "grass_variation:{balance:.3}}},biomes:{'biomesoplenty:marsh':{grass_variation:{enabled:false}}}}");
        var actual = new ColourPalette(baseline, server, local).grass(BIOME);
        check(actual.equals(new GrassVariation(false, "#405060", 0, 80, .3, .7, .2, 42L)),
            "Grass properties inherit individually across scopes and authorities");
        check(new ColourPalette(baseline, ColourOverrides.empty(), ColourOverrides.empty()).grass(BIOME)
            .equals(authored), "Untouched grass preserves authored settings");
        local = read("{global:{grass_variation:{pattern_seed:-9223372036854775808}}}");
        check(new ColourPalette(baseline, server, local).grass(BIOME).patternSeed() == Long.MIN_VALUE,
            "Exact signed pattern seed");
    }

    private static void invalidPreferences(Path directory) throws IOException {

        Path path = directory.resolve("colour-invalid.json5");
        String source = """
            // keep my notes
            {global:{water:17,grass:'#abcdef',fog:'STANDARD_WATER',sky:'GLOBAL',future:'keep'},
             namespaces:{'BAD':{water:'#123456'}},
             biomes:{'biomesoplenty:marsh':{water:'#123456',grass_variation:{enabled:'true',
               colour:'#xyzxyz',strength:NaN,scale:2,balance:1.01,softness:0,irregularity:Infinity,
               pattern_seed:9223372036854775808}}},future:{value:42}}
            """;
        Files.writeString(path, source);
        var loaded = ColourSettings.loadClient(path);
        check(loaded.warnings().size() == 12, "Per-property diagnostics: " + loaded.warnings());
        check(loaded.settings().global().colours().get("grass").equals("#ABCDEF"), "Valid neighbour retained");
        check(loaded.settings().rule(BIOME, BiomeColourSettings.Field.WATER).equals("#123456"), "Valid biome retained");
        check(loaded.settings().grass(BIOME, GrassVariation.defaults()).equals(GrassVariation.defaults()),
            "Invalid grass values inherit");
        check(Files.readString(path).contains("// keep my notes")
            && Files.readString(path).contains("water:17")
            && Files.readString(path).contains("future:{value:42}"), "Invalid input and custom comments preserved");
        var second = ColourSettings.loadClient(path);
        check(!second.written(), "Unchanged invalid values do not force rewrites");
        for (String seed : new String[]{"1.5", "'42'", "null", "Infinity", "-9223372036854775809"}) {
            var warnings = new ArrayList<String>();
            ColourSettings.decode(Json5Document.parse("{global:{grass_variation:{pattern_seed:" + seed + "}}}")
                .values(), "test", warnings);
            check(warnings.size() == 1, "Invalid seed " + seed);
        }
    }

    private static void lifecycle(Path directory) throws IOException {

        Path client = directory.resolve("colour-client.json5");
        var fresh = ColourSettings.loadClient(client);
        check(fresh.settings().equals(ColourOverrides.empty()), "Fresh client contains no defaults as overrides");
        check(fresh.written() && fresh.warnings().isEmpty(), "Fresh client saved");
        check(!ColourSettings.loadClient(client).written(), "Client load idempotent");
        Path server = directory.resolve("colour-server.json5");
        var grass = new GrassVariation(true, "#123456", .5, 32, .4, .8, .1, Long.MAX_VALUE);
        var authored = new BiomeColourSettings(Map.of("water", "#13234B"), Map.of(BIOME, Map.of("water", "NATIVE")),
            new GrassColourBook(Map.of(BIOME, grass)), Map.of("biomesoplenty", Map.of("grass", "#AABBCC")));
        var seeded = ColourSettings.loadServer(server, authored);
        check(seeded.warnings().isEmpty(), "Seed diagnostics: " + seeded.warnings());
        check(seeded.settings().global().colours().equals(authored.global()), "Server authored global");
        check(seeded.settings().rule(BIOME, BiomeColourSettings.Field.WATER).equals("NATIVE"), "Server authored biome");
        check(seeded.settings().grass(BIOME, GrassVariation.defaults()).equals(grass), "Server grass roundtrip");
        check(!ColourSettings.loadServer(server, authored).written(), "Server load idempotent");
        Files.writeString(server, "// deliberate removal\n{future:'keep'}");
        var removed = ColourSettings.loadServer(server, authored);
        check(removed.settings().equals(ColourOverrides.empty()), "Deleted preferences stay inherited");
        check(Json5Document.parse(Files.readString(server)).values().getAsJsonObject("global").isEmpty(),
            "No reinsertion of authored values");
        Files.writeString(server, "{broken:");
        var broken = ColourSettings.loadServer(server, authored);
        check(broken.settings().equals(ColourOverrides.empty()), "Malformed server inherits baseline");
        check(!broken.warnings().isEmpty() && !broken.written(), "Malformed file warning, no write");
        check(Files.readString(server).equals("{broken:"), "Malformed file untouched");
    }

    private static void populatedTemplate(Path directory) throws IOException {

        Path path = directory.resolve("colour-template.json5");
        var ids = List.of("minecraft:plains", BIOME);
        var loaded = ColourSettings.loadClient(path, ids);
        check(loaded.warnings().isEmpty(), "Template has no warnings");
        var document = Json5Document.parse(Files.readString(path)).values();
        check(document.getAsJsonObject("global").size() == 7, "Global colour template");
        for (String namespace : List.of("minecraft", "biomesoplenty")) {
            check(document.getAsJsonObject("namespaces").getAsJsonObject(namespace).size() == 7,
                "Namespace colour template: " + namespace);
        }

        var biomes = document.getAsJsonObject("biomes");
        for (String id : ids) {
            check(biomes.getAsJsonObject(id).size() == 7, "Seven colour fields, no active grass variation");
            for (var field : BiomeColourSettings.Field.values()) {
                check(loaded.settings().rule(id, field) == null, "Template inherits " + field);
            }
        }

        check(!ColourSettings.loadClient(path, ids).written(), "Template reload is idempotent");
        Files.writeString(path, "// personal note\n{global:{sky:'#102030'},"
            + "namespaces:{minecraft:{fog:'#405060'}},biomes:{'minecraft:plains':{water:'#123456',"
            + "grass_variation:{strength:.7}}},future:42}");
        loaded = ColourSettings.loadClient(path, ids);
        check(loaded.settings().rule("minecraft:plains", BiomeColourSettings.Field.WATER).equals("#123456"),
            "Existing colour preserved");
        check(loaded.settings().global().colours().get("sky").equals("#102030"), "Global override preserved");
        check(loaded.settings().namespaces().get("minecraft").colours().get("fog").equals("#405060"),
            "Namespace override preserved");
        check(loaded.settings().grass("minecraft:plains", GrassVariation.defaults()).strength() == .7,
            "Advanced variation preserved");
        check(Files.readString(path).contains("// personal note") && Files.readString(path).contains("future:42"),
            "Personal comments and unknown entries preserved");
        ColourSettings.loadClient(path, List.of("minecraft:forest"));
        biomes = Json5Document.parse(Files.readString(path)).values().getAsJsonObject("biomes");
        check(biomes.has(BIOME) && biomes.has("minecraft:forest"), "New entries added; old mod entries retained");
        Files.writeString(path, "{broken:");
        loaded = ColourSettings.loadClient(path, ids);
        check(!loaded.warnings().isEmpty() && Files.readString(path).equals("{broken:"),
            "Malformed file remains untouched");
    }

    private static Integer water(ColourPalette palette, String biome, int nativeWater) {

        return palette.resolve(biome, BiomeColourSettings.Field.WATER, nativeWater).rgb();
    }

    private static ColourOverrides read(String source) throws IOException {

        var warnings = new ArrayList<String>();
        var result = ColourSettings.decode(Json5Document.parse(source).values(), "test", warnings);
        check(warnings.isEmpty(), "Unexpected diagnostics: " + warnings);
        return result;
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
