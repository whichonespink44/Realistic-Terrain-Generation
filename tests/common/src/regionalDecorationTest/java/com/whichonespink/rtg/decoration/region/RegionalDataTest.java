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

import com.whichonespink.rtg.config.DecorationRegionSettings;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.config.WorldGenerationFile;
import com.whichonespink.rtg.config.WorldgenSettings;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.DecorationVariant;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

final class RegionalDataTest {

    static void recipes() throws Exception {

        String source = "{\"version\":1,\"biomes\":{\"minecraft:forest\":{\"suppressVanilla\":true,"
            + "\"suppressAll\":false,\"overrides\":{},\"brushes\":[],\"depositLimits\":{},\"vanillaFirst\":true}}}";
        for (String resource : List.of("data/rtg/worldgen/configured_feature/baseline_v1/decoration_recipe.json",
            "resourcepacks/approved_baseline/data/rtg/worldgen/configured_feature/decoration_recipe.json")) {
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
                if (!forest.brushes().isEmpty()) {
                    var copy = forest.variants().getFirst().copy("rtg:copy", "Copy");
                    var changed = copy.brushes(List.of());
                    check(!copy.brushes().isEmpty() && changed.brushes().isEmpty(), "Independent brush edits");
                    RecipeBook multi = fixture.with("minecraft:forest", forest.variants(List.of(
                        forest.variants().getFirst(), copy)));
                    check(multi.equals(RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(multi), RecipeBook.class)),
                        "Nonempty variant recipes round trip");
                }
            }
        }

        RecipeBook legacy = RecipeBook.GSON.fromJson(source, RecipeBook.class);
        check(RecipeBook.GSON.toJsonTree(legacy).equals(JsonParser.parseString(source)), "Legacy JSON preserved");
        BiomeRecipe original = legacy.recipe("minecraft:forest");
        check(original.variants().getFirst().id().equals("rtg:default"), "Legacy default variant");
        var variants = new ArrayList<DecorationVariant>();
        variants.add(new DecorationVariant("rtg:tall", "Tall forest", 70, List.of()));
        variants.add(new DecorationVariant("rtg:short", "Short forest", 30, List.of()));
        BiomeRecipe regional = original.variants(variants);
        variants.clear();
        check(regional.variants().size() == 2, "Detached recipe list");
        RecipeBook updated = legacy.with("minecraft:forest", regional);
        check(updated.version() == 2, "Schema promotion");
        RecipeBook roundTrip = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(updated), RecipeBook.class);
        check(updated.equals(roundTrip), "Variant JSON round trip");
        check(!RecipeBook.GSON.toJsonTree(regional).getAsJsonObject().has("brushes"),
            "No duplicate brush representation");
        check(regional.toggle("minecraft:test", false).vanillaFirst(false).mode(false, true)
            .deposit("minecraft:stone", null).variants().equals(regional.variants()), "Shared edits preserve variants");
        check(regional.brushes(List.of()).variants().get(1).equals(regional.variants().get(1)),
            "Legacy editing preserves other variants");
        check(regional.variants().getFirst().copy("rtg:copy", "Copy").id().equals("rtg:copy"), "Independent identity");
        boolean rejected = false;
        try {
            new RecipeBook(1, Map.of("minecraft:forest", regional));
        }
        catch (IllegalArgumentException expected) {
            rejected = true;
        }

        check(rejected, "Old schema rejects explicit variants");
        for (List<DecorationVariant> invalid : List.of(List.<DecorationVariant>of(),
            List.of(new DecorationVariant("rtg:zero", "Zero", 0, List.of())),
            List.of(regional.variants().getFirst(), regional.variants().getFirst()))) {
            rejected = false;
            try {
                original.variants(invalid);
            }
            catch (IllegalArgumentException expected) {
                rejected = true;
            }

            check(rejected, "Invalid variant list rejected");
        }
    }

    static void settings(Path output) throws Exception {

        var settings = new DecorationRegionSettings(2, .3, Map.of(
            "minecraft:forest", new DecorationRegionSettings.Override(.5, null),
            "minecraft:birch_forest", new DecorationRegionSettings.Override(null, .1)));
        check(settings.geometry("minecraft:forest", 2).size() == 1024, "Biome-size coupling");
        check(settings.geometry("minecraft:forest", 1).blending() == .3, "Blend inheritance");
        check(settings.geometry("minecraft:birch_forest", 1).size() == 2048, "Size inheritance");
        check(settings.equals(DecorationRegionSettings.fromJson(settings.toJson())), "Settings round trip");
        check(!settings.with("minecraft:forest", null).toJson().getAsJsonObject("biomes").has("minecraft:forest"),
            "Reset removes override");
        JsonObject invalid = settings.toJson();
        invalid.addProperty("blending", .5);
        boolean rejected = false;
        try {
            DecorationRegionSettings.fromJson(invalid);
        }
        catch (IOException expected) {
            rejected = true;
        }

        check(rejected, "Core-destroying blending rejected");
        Path directory = Files.createTempDirectory(output, "regional-data-");
        Path config = directory.resolve("worldgen.json5");
        Files.writeString(config, "{regional_decoration:" + settings.toJson() + "}");
        var loaded = WorldgenSettings.load(config);
        check(loaded.settings().regionalDecoration().equals(settings), "New-world config reads overrides");
        var defaults = GenerationPolicies.fromDefaults(loaded.settings());
        check(GenerationPolicies.fromJson(defaults.toJson()).equals(defaults), "Policy round trip");
        var active = WorldGenerationFile.load(directory.resolve("world"), defaults);
        var reset = GenerationPolicies.gameplayFriendly();
        active.save(reset);
        check(active.policies().equals(defaults), "Saving preserves active snapshot");
        check(WorldGenerationFile.load(directory.resolve("world"), defaults).policies().equals(reset),
            "Restart reads reset settings and removes override keys");
        check(GenerationPolicies.fromJson(new JsonObject()).regionalDecoration()
            .equals(DecorationRegionSettings.defaults()), "Old world defaults");
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
