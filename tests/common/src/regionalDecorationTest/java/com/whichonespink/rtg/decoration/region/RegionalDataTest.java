package com.whichonespink.rtg.decoration.region;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.RegionalSettings;
import com.whichonespink.rtg.config.WorldGenerationFile;
import com.whichonespink.rtg.config.WorldgenSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.region.RegionVariant;
import com.whichonespink.rtg.region.RegionalBook;

final class RegionalDataTest {

    static void recipes() throws Exception {

        String resource = "data/rtg/worldgen/configured_feature/baseline_v1/decoration_recipe.json";
        try (var stream = RegionalDataTest.class.getClassLoader().getResourceAsStream(resource)) {
            check(stream != null, "Bundled recipe fixture exists");
            JsonObject json = JsonParser.parseString(new String(stream.readAllBytes(),
                StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("config");
            RecipeBook fixture = RecipeBook.GSON.fromJson(json, RecipeBook.class);
            // These optional legacy fields were already filled by the original constructor.
            for (var entry : json.getAsJsonObject("biomes").entrySet()) {
                JsonObject recipe = entry.getValue().getAsJsonObject();
                if (!recipe.has("depositLimits")) {
                    recipe.add("depositLimits", new JsonObject());
                }

                if (!recipe.has("vanillaFirst")) {
                    recipe.addProperty("vanillaFirst", false);
                }
            }

            check(RecipeBook.GSON.toJsonTree(fixture).equals(json), "Bundled recipe JSON preserved: " + resource);
            BiomeRecipe forest = fixture.recipe("minecraft:forest");
            var original = forest.brushes();
            check(!original.isEmpty() && forest.savedVariant("rtg:original_forest") == null, "Forest base promoted");
            var inherited = forest.brushesFor("rtg:original_forest");
            var overridden = forest.inherit("rtg:original_forest", false);
            var changed = overridden.brushes(List.of());
            check(changed.brushesFor("rtg:original_forest").equals(inherited), "Override independent from base edits");
            var dormant = changed.inherit("rtg:original_forest", true);
            var loaded = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(dormant), BiomeRecipe.class);
            check(loaded.brushesFor("rtg:original_forest").isEmpty(), "Dormant data excluded after reload");
            check(loaded.inherit("rtg:original_forest", false).brushesFor("rtg:original_forest").equals(original),
                "Restored saved override after reload");
            var empty = forest.save(new DecorationVariant("rtg:original_forest", List.of()));
            check(empty.brushesFor("rtg:original_forest").isEmpty(), "Empty override suppresses base");
            check(empty.inherit("rtg:original_forest", true).brushesFor("rtg:original_forest").equals(original),
                "Base remains available after empty override");
            check(forest.variants(List.of()).brushes().equals(original), "Removing variants preserves base");
        }

        var fallback = RegionalBook.empty();
        check(fallback.variants("minecraft:stony_peaks").getFirst()
            .equals(new RegionVariant("rtg:stony_peaks", "Stony Peaks", 1)), "Vanilla fallback identity");
        check(fallback.variants("example:highland/oaks").getFirst()
            .equals(new RegionVariant("rtg:example/highland/oaks", "Highland Oaks", 1)), "Addon fallback identity");
        var variants = new ArrayList<RegionVariant>();
        variants.add(new RegionVariant("rtg:tall", "Tall forest", 70));
        variants.add(new RegionVariant("rtg:short", "Short forest", 30));
        var regions = RegionalBook.empty().with("minecraft:forest", variants);
        variants.clear();
        var authored = regions.variants("minecraft:forest");
        check(authored.size() == 2 && authored.getFirst().id().equals("rtg:tall"), "Detached authored order");
        check(regions.eligible("minecraft:forest").getFirst().id().equals("rtg:short"), "Stable execution order");
        check(regions.equals(RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(regions), RegionalBook.class)),
            "Regional JSON round trip");
        var regional = BiomeRecipe.empty().variants(List.of(new DecorationVariant("rtg:tall", List.of()),
            new DecorationVariant("rtg:short", List.of())));
        RecipeBook updated = RecipeBook.empty().with("minecraft:forest", regional);
        check(updated.orphanedVariants(regions).isEmpty(), "Bound recipes");
        var disabled = regions.with("minecraft:forest",
            List.of(authored.getFirst(), new RegionVariant("rtg:short", 0)));
        check(updated.orphanedVariants(disabled).isEmpty(), "Inactive recipes remain valid");
        var missing = regions.with("minecraft:forest", List.of(authored.getFirst()));
        var problems = updated.orphanedVariants(missing);
        check(problems.size() == 1 && problems.getFirst().contains("rtg:short")
            && problems.getFirst().contains("minecraft:forest"), "Missing variant diagnostic");
        check(updated.equals(RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(updated), RecipeBook.class)),
            "Brush JSON round trip");
        check(RecipeBook.GSON.toJsonTree(regional).getAsJsonObject().has("brushes"),
            "Explicit base alongside overrides");
        check(regional.toggle("minecraft:test", false).vanillaFirst(false).mode(false, true)
            .deposit("minecraft:stone", null).variants().equals(regional.variants()), "Shared edits preserve variants");
        check(regional.brushes(List.of()).variants().get(1).equals(regional.variants().get(1)),
            "Editing preserves other variants");
        for (int version : List.of(1, 2, 3)) {
            boolean rejected = false;
            try {
                new RecipeBook(version, Map.of("minecraft:forest", regional));
            }
            catch (IllegalArgumentException expected) {
                rejected = true;
            }

            check(rejected, "Retired recipe schema");
        }

        for (var invalid : List.of(List.<RegionVariant>of(), List.of(new RegionVariant("rtg:zero", 0)),
            List.of(authored.getFirst(), authored.getFirst()))) {
            boolean rejected = false;
            try {
                regions.with("minecraft:forest", invalid);
            }
            catch (IllegalArgumentException expected) {
                rejected = true;
            }

            check(rejected, "Invalid variant list rejected");
        }
    }

    static void settings(Path output) throws Exception {

        var settings = new RegionalSettings(2, .3, Map.of(
            "minecraft:forest", new RegionalSettings.Override(.5, null),
            "minecraft:birch_forest", new RegionalSettings.Override(null, .1)));
        check(settings.geometry("minecraft:forest", 2).size() == 1024, "Biome-size coupling");
        check(settings.geometry("minecraft:forest", 1).blending() == .3, "Blend inheritance");
        check(settings.geometry("minecraft:birch_forest", 1).size() == 2048, "Size inheritance");
        check(settings.equals(RegionalSettings.fromJson(settings.toJson())), "Settings round trip");
        check(!settings.with("minecraft:forest", null).toJson().getAsJsonObject("biomes").has("minecraft:forest"),
            "Reset removes override");
        JsonObject invalid = settings.toJson();
        invalid.addProperty("blending", .5);
        boolean rejected = false;
        try {
            RegionalSettings.fromJson(invalid);
        }
        catch (IOException expected) {
            rejected = true;
        }

        check(rejected, "Core-destroying blending rejected");
        Path directory = Files.createTempDirectory(output, "regional-data-");
        Path config = directory.resolve("worldgen.json5");
        Files.writeString(config, "{regional_biomes:" + settings.toJson() + "}");
        var loaded = WorldgenSettings.load(config);
        check(loaded.settings().regionalBiomes().equals(settings), "New-world config reads overrides");
        var defaults = GenerationPolicies.fromDefaults(loaded.settings());
        check(GenerationPolicies.fromJson(defaults.toJson()).equals(defaults), "Policy round trip");
        var active = WorldGenerationFile.load(directory.resolve("world"), defaults);
        var reset = GenerationPolicies.gameplayFriendly();
        active.save(reset);
        check(active.policies().equals(defaults), "Saving preserves active snapshot");
        check(WorldGenerationFile.load(directory.resolve("world"), defaults).policies().equals(reset),
            "Restart reads reset settings and removes override keys");
        check(GenerationPolicies.fromJson(new JsonObject()).regionalBiomes()
            .equals(RegionalSettings.defaults()), "Old world defaults");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
