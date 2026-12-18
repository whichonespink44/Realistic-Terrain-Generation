package com.whichonespink.rtg.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Checks client and world-generation settings loading, validation and migration.
 *
 * <p>Temporary files exercise first-run defaults, partial configuration, invalid values and legacy
 * keys. Assertions verify that valid neighbouring values, unknown entries and user comments
 * survive loading, and that unchanged files aren't repeatedly rewritten.</p>
 */
final class SettingsLoaderTest {

    private SettingsLoaderTest() {

    }

    static void run(Path directory) throws IOException {

        Path underground = directory.resolve("underground.json5");
        Files.writeString(underground, "{world_creation:{underground_rivers:false}}");
        check(!WorldgenSettings.load(underground).settings().worldCreation().undergroundRivers(),
            "Dedicated server default accepts false");
        check(!WorldgenSettings.load(underground).settings().worldCreation().undergroundRivers(),
            "Reload retains the explicit server choice");
        terrainPreparation(directory);
        clientSettings(directory);
        worldgenSettings(directory);
        numericSettings(directory);
        generationPolicies(directory);
        legacyFile(directory);
    }

    private static void terrainPreparation(Path directory) throws IOException {

        Path path = directory.resolve("performance.json5");
        var initial = TerrainPreparation.load(path);
        check(initial.written() && initial.settings() == TerrainPreparation.AGGRESSIVE, "Aggressive first load");
        check(!TerrainPreparation.load(path).written(), "Unchanged performance settings are stable");
        Files.writeString(path, "{/*keep*/ extra: true, terrain_preparation: 'Standard'}");
        check(TerrainPreparation.load(path).settings() == TerrainPreparation.STANDARD, "Case-insensitive mode");
        for (TerrainPreparation mode : TerrainPreparation.values()) {
            mode.save(path);
            check(TerrainPreparation.load(path).settings() == mode, "Saved preparation mode " + mode);
            check(mode.releaseAfterCarving() == (mode != TerrainPreparation.STANDARD), "Release policy " + mode);
            check(mode.deferDuringBiomes() == (mode == TerrainPreparation.AGGRESSIVE), "Deferral policy " + mode);
        }

        String saved = Files.readString(path);
        check(saved.contains("/*keep*/") && saved.contains("extra"), "Preserved unrelated config");
        Files.writeString(path, "{terrain_preparation: 'unknown'}");
        var invalid = TerrainPreparation.load(path);
        check(invalid.settings() == TerrainPreparation.AGGRESSIVE && !invalid.warnings().isEmpty(), "Invalid mode");
        check(Files.readString(path).contains("unknown"), "Preserved invalid value");
    }

    private static void generationPolicies(Path directory) throws IOException {

        Path path = directory.resolve("generation-policies.json5");
        Files.writeString(path, """
            // preserve my choices
            {world_creation:{biome_region_size:1.4, river_spacing:1.8},
             biome_exclusions:{excluded:['minecraft:forest', 12, 'biomesoplenty:fungal_jungle'],
                               fallback_biome:'minecraft:desert'},
             features:{suppress_sand_disks:false, suppress_vanilla_icebergs:false,
                       restrict_stone_deposits:false, protect_surface_from_carvers:false}, extra:'keep'}
            """);
        var loaded = WorldgenSettings.load(path);
        var settings = loaded.settings();
        check(settings.worldCreation().equals(new CreationSettings(1.4, 1, 0, 1.8)), "Partial creation defaults");
        check(settings.biomeExclusions().excluded().size() == 2, "Invalid list item ignored individually");
        check(loaded.warnings().size() == 1, "Invalid list entry diagnosed once");
        check(settings.biomeExclusions().fallbackBiome().equals("minecraft:desert"), "Custom fallback retained");
        var policy = settings.featurePolicies();
        check(policy.restores("minecraft:disk_sand") && !policy.restores("minecraft:disk_clay"),
            "Disk restoration switches are independent");
        check(policy.restores("minecraft:iceberg_blue") && policy.restores("minecraft:blue_ice"),
            "Iceberg restoration includes supporting blue ice");
        check(!policy.restores("other:disk_sand"), "Restoration does not override another mod's features");
        check(!policy.restrictStoneDeposits() && !policy.protectSurfaceFromCarvers(), "Restoration flags loaded");
        var migrated = Json5Document.parse(Files.readString(path)).values().getAsJsonObject("features");
        check(!migrated.has("restrict_stone_deposits") && !migrated.get("suppress_non_ore_deposits").getAsBoolean(),
            "Old deposit setting renamed without losing false");
        check(!WorldgenSettings.load(path).written(), "Migrated comments remain stable");
        check(Files.readString(path).contains("extra:'keep'")
            && Files.readString(path).contains("// preserve my choices"), "Config upgrade retains private text");
    }

    private static void clientSettings(Path directory) throws IOException {

        Path path = directory.resolve("client-settings.json5");
        var first = ClientSettings.load(path);
        check(first.settings().equals(new ClientSettings(true, false)), "Fresh public client defaults");
        check(first.written() && first.warnings().isEmpty(), "Fresh client file created");
        check(!ClientSettings.load(path).written(), "No repeated client rewrite");
        Files.writeString(path,
            "// personal comment\n{snowLayerSmoothLightingFix:false, embedScreenshotDebugData:true, "
                + "unknown: ['keep', 0x10]}");
        var configured = ClientSettings.load(path);
        check(configured.settings().equals(new ClientSettings(false, true)), "Valid client choices applied");
        check(configured.warnings().isEmpty(), "Unknown entry allowed");
        check(Files.readString(path).contains("unknown: ['keep', 0x10]"), "Unknown text retained");
        check(Files.readString(path).contains("// personal comment"), "Personal comment retained");
        String[] invalid = {"'false'", "1", "null", "{}", "[]"};
        for (String value : invalid) {
            Files.writeString(path, "{snowLayerSmoothLightingFix:" + value + ", embedScreenshotDebugData:true}");
            var result = ClientSettings.load(path);
            check(result.settings().equals(new ClientSettings(true, true)), "Only invalid setting falls back");
            check(result.warnings().size() == 1, "One typed warning: " + result.warnings());
            check(result.warnings().getFirst().contains(path.toString())
                && result.warnings().getFirst().contains("snowLayerSmoothLightingFix"), "Warning identifies file/key");
            check(Files.readString(path).contains("snowLayerSmoothLightingFix:" + value), "Invalid value retained");
        }

        String malformed = "// do not lose this\n{snowLayerSmoothLightingFix:";
        Files.writeString(path, malformed);
        var failed = ClientSettings.load(path);
        check(failed.settings().equals(new ClientSettings(true, false)), "Malformed file defaults");
        check(!failed.written() && failed.warnings().size() == 1, "Malformed file warning");
        check(Files.readString(path).equals(malformed), "Malformed client file unchanged");
        Files.writeString(path, "{embedScreenshotDebugData:'true'}");
        var invalidMetadata = ClientSettings.load(path);
        check(!invalidMetadata.settings().embedScreenshotDebugData(), "Invalid diagnostic setting stays off");
    }

    private static void worldgenSettings(Path directory) throws IOException {

        Path path = directory.resolve("worldgen-settings.json5");
        var first = WorldgenSettings.load(path);
        check(first.settings().equals(WorldgenSettings.defaults()), "Worldgen defaults unchanged");
        String text = Files.readString(path);
        check(!text.contains("_comment_advanced_performance"), "Performance guidance is a comment");
        check(text.contains("before -jar") && text.contains("-Drtg.disableRiverColumnCache=true"),
            "JVM guidance included");
        check(!WorldgenSettings.load(path).written(), "Worldgen guidance idempotent");
        var document = Json5Document.parse(text).values();
        for (String category : new String[]{"world_creation", "biome_exclusions", "structures", "features"}) {
            for (String key : document.getAsJsonObject(category).keySet()) {
                String closing = "</rtg:help:" + category + "." + key + "> */";
                int end = text.indexOf(closing) + closing.length();
                check(text.contains(closing) && text.substring(end).stripLeading().startsWith(key + ":"),
                    "Each setting has adjacent guidance: " + key);
            }
        }

        Path conflict = directory.resolve("deposit-key-conflict.json5");
        Files.writeString(conflict,
            "{features:{restrict_stone_deposits:false,suppress_non_ore_deposits:true}}");
        check(WorldgenSettings.load(conflict).settings().featurePolicies().restrictStoneDeposits(),
            "Explicit new deposit key takes precedence");
        for (boolean tree : new boolean[]{false, true}) {
            for (boolean marker : new boolean[]{false, true}) {
                Files.writeString(path, "{features:{suppress_azalea_tree_gen:" + tree
                    + ",suppress_azalea_marker:" + marker + "}}");
                var result = WorldgenSettings.load(path);
                check(result.settings().equals(new WorldgenSettings(tree, marker)), "Independent marker/tree settings");
            }
        }

        Files.writeString(path, "{features:{suppress_azalea_tree_gen:'false',suppress_azalea_marker:true}}");
        var invalid = WorldgenSettings.load(path);
        check(invalid.settings().equals(new WorldgenSettings(false, true)), "Sibling setting retained");
        check(invalid.warnings().getFirst().contains("features.suppress_azalea_tree_gen"), "Qualified warning");
        Files.writeString(path, "{features:false, unknown: 1}");
        var section = WorldgenSettings.load(path);
        check(section.settings().equals(WorldgenSettings.defaults()), "Invalid section defaults");
        check(section.warnings().size() == 1 && section.warnings().getFirst().contains("features"),
            "One section warning");
        check(Files.readString(path).contains("features:false"), "Invalid section not replaced");
    }

    private static void numericSettings(Path directory) throws IOException {

        Path path = directory.resolve("creation-settings.json5");
        var defaults = ConfigValues.defaults("{}");
        String[] invalid = {"NaN", "Infinity", "-Infinity", "1e999999999999", "1000000", "0.49", "'1.5'", "null"};
        for (String value : invalid) {
            Files.writeString(path,
                "{world_creation:{biome_region_size:" + value + ",continental_size:1.5,river_spacing:2}}");
            var values = ConfigValues.load(path, defaults, Map.of());
            var result = values.result(CreationSettings.read(values.section("world_creation")));
            check(result.settings().equals(new CreationSettings(1, 1.5, 0, 2)),
                "Invalid number defaults without clamping");
            check(result.warnings().size() == 1
                && result.warnings().getFirst().contains("world_creation.biome_region_size"), "Numeric warning");
            check(Files.readString(path).contains("biome_region_size:" + value), "Numeric spelling retained");
        }

        Files.writeString(path,
            "{world_creation:{biome_region_size:0x2, continental_size:.5, land_ocean_balance:-1, river_spacing:1.5}}");
        var values = ConfigValues.load(path, defaults, Map.of());
        var result = values.result(CreationSettings.read(values.section("world_creation")));
        check(result.settings().equals(new CreationSettings(2, .5, -1, 1.5)), "JSON5 numeric values accepted");
        check(result.warnings().isEmpty(), "Valid boundary numbers accepted");
    }

    private static void legacyFile(Path directory) throws IOException {

        Path legacy = directory.resolve("legacy-client.json");
        Path current = directory.resolve("legacy-client.json5");
        String original = "{\"snowLayerSmoothLightingFix\":false,\"embedScreenshotDebugData\":true}";
        Files.writeString(legacy, original);
        var result = ClientSettings.load(current);
        check(result.settings().equals(new ClientSettings(true, false)), "Legacy file not an alternative source");
        check(result.warnings().size() == 1 && result.warnings().getFirst().contains("legacy config is ignored"),
            "Legacy path warning");
        check(Files.readString(legacy).equals(original), "Legacy file unchanged");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
