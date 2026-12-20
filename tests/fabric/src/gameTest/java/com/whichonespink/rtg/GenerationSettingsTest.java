package com.whichonespink.rtg;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.colour.BiomeColourSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.terrain.TerrainFunctions;

/**
 * Checks generation settings schemas, terrain profiles and snapshot round trips.
 *
 * <p>Covers older snapshot input and the boundaries between settings groups, including preservation of recipes
 * and colours.
 */
public final class GenerationSettingsTest {

    @GameTest
    public void renamedSettings(GameTestHelper test) throws Exception {

        Gson json = new Gson();
        test.assertTrue(
            !BuiltInRegistries.FEATURE.containsKey(Identifier.fromNamespaceAndPath("rtg", "forest_experiment")),
            "Retired forest feature is no longer registered");
        var defaults = GenerationSettings.completePreset();
        for (var preset : new GenerationSettings[]{defaults, defaults.withElevation(.1).withFactor(1.2)}) {
            JsonObject saved = json.toJsonTree(preset).getAsJsonObject();
            test.assertTrue(saved.keySet().equals(Set.of("elevation", "factor", "coast", "profile",
                "colours", "simplex", "decorations", "regions", "world", "surface")), "Serialized terrain field names");
            JsonObject coast = saved.getAsJsonObject("coast");
            coast.addProperty("oceanFloor", 18);
            coast.addProperty("shelfHeight", 49);
            coast.addProperty("oceanAt", -.23);
            coast.addProperty("landAt", .27);
            GenerationSettings loaded = json.fromJson(saved, GenerationSettings.class);
            test.assertTrue(loaded.coast().equals(new GenerationSettings.CoastSettings(18, 49, -.23, .27)),
                "Custom coast values survive loading");
            test.assertTrue(loaded.profile().equals(preset.profile()), "Terrain profile survives loading");
            test.assertTrue(saved.equals(json.toJsonTree(loaded)), "All authored fields round-trip");
            JsonObject oldSnapshot = saved.deepCopy();
            JsonObject retired = new JsonObject();
            retired.addProperty("enabled", true);
            retired.addProperty("treesEnabled", false);
            oldSnapshot.add("forest", retired);
            test.assertTrue(saved.equals(json.toJsonTree(json.fromJson(oldSnapshot, GenerationSettings.class))),
                "Retired forest data is ignored without changing other authored settings");
        }

        String resource = "/data/rtg/baseline_v1/approved_settings.json";
        try (var input = GenerationSettingsTest.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new AssertionError("Missing approved settings: " + resource);
            }

            JsonObject saved = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                .getAsJsonObject();
            GenerationSettings loaded = json.fromJson(saved, GenerationSettings.class);
            checkContinents(test, loaded, defaults);
            test.assertTrue(saved.get("profile").equals(json.toJsonTree(loaded.profile())),
                "Approved terrain profile survives loading");
            JsonObject loadedCoast = json.toJsonTree(loaded.coast()).getAsJsonObject();
            loadedCoast.remove("cliffs");
            loadedCoast.remove("palettes");
            test.assertTrue(saved.get("coast").equals(loadedCoast), "Approved coast settings survive loading");
            test.assertTrue(loaded.coast().cliffs().equals(GenerationSettings.CliffHeights.defaults()),
                "Approved settings receive the default cliff range");

            // Compare loaded sections after their existing default normalization.
            RecipeBook recipes = json.fromJson(saved.get("decorations"), RecipeBook.class);
            test.assertTrue(json.toJsonTree(recipes).equals(json.toJsonTree(loaded.decorations())),
                "Approved biome recipes survive loading");
            BiomeColourSettings colours = json.fromJson(saved.get("colours"), BiomeColourSettings.class);
            test.assertTrue(json.toJsonTree(colours).equals(json.toJsonTree(loaded.colours())),
                "Approved colours survive loading");
        }

        var original = GenerationSettings.completePreset();
        var cliffs = new GenerationSettings.CliffHeights(8, 36);
        var changed = original.withCoast(original.coast().withCliffs(cliffs));
        test.assertTrue(json.fromJson(json.toJson(changed), GenerationSettings.class).equals(changed),
            "Custom cliff heights survive saving and loading");
        test.assertTrue(changed.coast().withOceanFloor(20).withShelfHeight(45).withOceanAt(-.2).withLandAt(.2)
            .cliffs().equals(cliffs), "Other coastal edits preserve cliff heights");
        var comparison = changed.withCoast(changed.coast().withCliffs(new GenerationSettings.CliffHeights(
            8, 36, GenerationSettings.CliffSurface.BIOME)));
        test.assertTrue(json.fromJson(json.toJson(comparison), GenerationSettings.class).equals(comparison),
            "Cliff surface comparison survives saving and loading");
        var previousCliffs = json.toJsonTree(changed).getAsJsonObject();
        previousCliffs.getAsJsonObject("coast").getAsJsonObject("cliffs").remove("surfaces");
        test.assertTrue(json.fromJson(previousCliffs, GenerationSettings.class).equals(changed),
            "Existing authored cliff heights acquire styles without changing their range");
        var old = json.toJsonTree(changed).getAsJsonObject();
        old.getAsJsonObject("coast").remove("cliffs");
        test.assertTrue(json.fromJson(old, GenerationSettings.class).equals(original),
            "Older settings receive default cliffs without changing other authored values");
        for (double[] bounds : new double[][]{{-1, 25}, {13, 65}, {25, 13}, {Double.NaN, 25}, {13, Double.POSITIVE_INFINITY}}) {
            boolean rejected = false;
            try {
                new GenerationSettings.CliffHeights(bounds[0], bounds[1]);
            }
            catch (IllegalArgumentException expected) {
                rejected = true;
            }

            test.assertTrue(rejected, "Invalid cliff bounds are rejected");
        }

        settingsBoundaries(test, json);
        test.succeed();
    }

    private static void settingsBoundaries(GameTestHelper test, Gson json) {

        String[] paths = {"elevation", "factor", "coast.oceanFloor", "coast.shelfHeight", "coast.oceanAt",
            "coast.landAt", "profile.plainsHeight", "profile.plainsRelief", "profile.mountainHeight",
            "profile.mountainRelief", "profile.scale"};
        double[] minima = {-.2, .5, -30, 14, -.4, .02, 68, 0, 140, 20, .3};
        double[] maxima = {.2, 2, 50, 62, -.12, .5, 100, 16, 210, 85, 1.5};
        for (int i = 0; i < paths.length; i++) {
            for (double value : new double[]{minima[i], maxima[i], Math.nextDown(minima[i]),
                Math.nextUp(maxima[i]), Double.NaN, Double.POSITIVE_INFINITY}) {
                JsonObject saved = json.toJsonTree(GenerationSettings.completePreset()).getAsJsonObject();
                String[] path = paths[i].split("\\.");
                JsonObject section = saved;
                if (path.length == 2) {
                    section = saved.getAsJsonObject(path[0]);
                }

                section.addProperty(path[path.length - 1], value);
                boolean accepted = false;
                try {
                    GenerationSettings loaded = json.fromJson(saved, GenerationSettings.class);
                    test.assertTrue(saved.equals(json.toJsonTree(loaded)), "Boundary value survives loading");
                    accepted = true;
                }
                catch (RuntimeException exception) {

                    // Invalid values must be rejected by the settings constructor.
                }

                test.assertTrue(accepted == (value == minima[i] || value == maxima[i]),
                    "Terrain validation boundary: " + paths[i]);
            }
        }

        JsonObject minimal = new JsonObject();
        minimal.addProperty("elevation", 0);
        minimal.addProperty("factor", 1);
        test.assertTrue(json.fromJson(minimal, GenerationSettings.class).equals(GenerationSettings.completePreset()),
            "Missing sections retain defaults");
        JsonObject world = new JsonObject();
        test.assertTrue(json.fromJson(world, WorldLayoutSettings.class)
            .equals(WorldLayoutSettings.defaults()), "Missing world fields retain defaults");
        JsonObject legacy = minimal.deepCopy();
        legacy.addProperty("complete", false);
        legacy.addProperty("profiles", true);
        legacy.addProperty("customTerrain", false);
        legacy.addProperty("jaggedness", .7);
        legacy.add("hills", new JsonObject());
        test.assertTrue(json.fromJson(legacy, GenerationSettings.class).equals(GenerationSettings.completePreset()),
            "Retired mode fields do not change the active terrain settings");
    }

    private static void checkContinents(GameTestHelper test, GenerationSettings approved,
                                        GenerationSettings defaults) throws IOException {

        var authored = TerrainFunctions.build(approved);
        var fallback = TerrainFunctions.build(defaults);
        String folder = "/data/rtg/worldgen/density_function/baseline_v1/terrain/";
        for (String name : Set.of("base/continents", "complete/landmass", "complete/coast_detail")) {
            try (var input = GenerationSettingsTest.class.getResourceAsStream(folder + name + ".json")) {
                if (input == null) {
                    throw new AssertionError("Missing approved function " + name);
                }

                String json = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                var expected = JsonParser.parseString(json.replace("rtg:baseline_v1/terrain/", "rtg:terrain/"));
                test.assertTrue(expected.equals(authored.get(name)), "Approved continental function " + name);
                test.assertTrue(expected.equals(fallback.get(name)), "Default continental function " + name);
            }
        }
    }
}
