package com.whichonespink.rtg.surface.rock;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTestHelper;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;

public final class WindsweptCoverTest {

    @GameTest
    public void coherentCoverKeepsExposedFacesAndAuthoredControls(GameTestHelper test) {

        var settings = RockSurfaceSettings.defaults().with(14, 5).with(31, .3).with(32, 47).with(33, .82);
        for (double weather : new double[]{-1, -.5, 0, .5, 1}) {
            test.assertTrue(material(settings, 2, 2, weather) == 8, "Gentle interiors retain continuous turf");
            test.assertTrue(material(settings, 30, 30, weather) == 9,
                "Exposed slopes retain the second cover material");
            test.assertTrue(material(settings, 60, 0, weather) == -1,
                "Gentle surroundings cannot paint over a steep local face");
            boolean leftTurf = false;
            for (int step = 0; step <= 470; step++) {
                int material = material(settings, step / 10.0, 12, weather);
                if (material != 8) {
                    leftTurf = true;
                }

                test.assertTrue(!leftTurf || material != 8,
                    "A steadily steepening hillside does not acquire a second turf ring");
            }
        }

        test.assertTrue(material(settings, 12, 12, 0) == 8,
            "A narrow near-miss joins the turf edge");
        test.assertTrue(material(settings, 16, 12, 0) == 9,
            "Edge bleed does not spread across clearly exposed ground");
        test.assertTrue(material(settings.with(31, 1), 30, 30, 0) == 8,
            "Cover bias still allows more turf without changing the palette");
        test.assertTrue(material(settings.with(32, 20), 30, 30, 0) == -1,
            "The authored maximum slope still limits cover");
        test.succeed();
    }

    @GameTest
    public void migratedBiomesUseAuthoredSurfaces(GameTestHelper test) throws IOException {

        GenerationSettings settings;
        try (var stream = WindsweptCoverTest.class.getResourceAsStream(
            "/data/rtg/baseline_v1/approved_settings.json")) {
            if (stream == null) {
                throw new IOException("Missing approved settings");
            }

            settings = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8),
                GenerationSettings.class);
        }

        var surface = settings.surface();
        for (String name : List.of("windswept_hills", "windswept_gravelly_hills", "windswept_forest",
            "windswept_savanna", "stony_peaks", "jagged_peaks", "frozen_peaks")) {
            String biome = "minecraft:" + name;
            var features = surface.ground().features(biome);
            test.assertTrue(features.treatment().mode() == Mode.REPLACE, biome + " owns its surface");
            test.assertTrue(!surface.rocks().containsKey(biome), biome + " has no legacy rock override");
        }

        test.succeed();
    }

    @GameTest
    public void globalRockMixLeavesMigratedBiomesAlone(GameTestHelper test) {

        var stone = JsonParser.parseString("""
            {"type":"minecraft:block","result_state":{"Name":"minecraft:stone"}}
            """);
        var rule = RockSurfaceRules.apply(stone, RockSurfaceSettings.defaults()).toString();
        test.assertTrue(rule.contains("minecraft:snowy_slopes"), "Snowy Slopes retains legacy rock shading");
        for (String name : List.of("stony_peaks", "jagged_peaks", "frozen_peaks")) {
            test.assertTrue(!rule.contains("minecraft:" + name), "Global rock mix excludes " + name);
        }

        test.assertTrue(!rule.contains("minecraft:windswept_"), "Global rock mix excludes windswept biomes");
        test.succeed();
    }

    @GameTest
    public void woodlandFloorStillFavoursShelteredSoil(GameTestHelper test) {

        var settings = RockSurfaceSettings.defaults().with(14, 6).with(32, 47).with(33, .82);
        test.assertTrue(RockSurfaceRule.slopeCoverMaterial(settings, .4, .4, 20, 0, 0) == 9,
            "Sheltered woodland retains soil");
        test.assertTrue(RockSurfaceRule.slopeCoverMaterial(settings, .4, .4, -20, 0, 0) == 8,
            "Exposed woodland retains turf");
        test.assertTrue(RockSurfaceRule.slopeCoverMaterial(settings, 2, .4, 20, 0, 0) == -1,
            "The maximum cover slope still exposes rock");
        test.succeed();
    }

    private static int material(RockSurfaceSettings settings, double localAngle, double broadAngle, double weather) {

        return RockSurfaceRule.slopeCoverMaterial(settings, Math.tan(Math.toRadians(localAngle)),
            Math.tan(Math.toRadians(broadAngle)), 0, 0, weather);
    }
}
