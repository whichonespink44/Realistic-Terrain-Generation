package com.whichonespink.rtg.terrain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.SurfaceBook;

/**
 * Checks generated terrain settings and density graphs against saved fingerprints.
 *
 * <p>The authored terrain runs with mountain caves enabled and disabled. The test verifies
 * independent JSON output, compiles each variant with the GameTest registries and samples finite
 * density values. It restores the diagnostic switch after checking both modes.</p>
 */
public final class TerrainSettingsTest {

    @GameTest
    public void preservedGeneratorSettings(GameTestHelper test) throws Exception {

        var tuning = authoredSettings();
        String previous = System.getProperty("rtg.disableMountainCaves");
        JsonObject hashes = new JsonObject();
        try {
            for (boolean disabled : new boolean[]{false, true}) {
                System.setProperty("rtg.disableMountainCaves", Boolean.toString(disabled));
                JsonObject graph = new JsonObject();
                var functions = TerrainFunctions.build(tuning);

                for (var function : new TreeMap<>(functions).entrySet()) {
                    graph.add(function.getKey(), function.getValue());
                }

                JsonObject settings = TerrainSettingsBuilder.build(tuning);
                var inactive = tuning.surface().ground().base("minecraft:grove", SurfaceBook.Base.inherit());
                test.assertTrue(settings.equals(TerrainSettingsBuilder.build(tuning.withSurface(
                    tuning.surface().ground(inactive)))), "Base overrides stay inactive under Inherit");
                graph.add("settings", SurfaceGraphBaseline.restore(settings));
                hashes.addProperty("complete/caves_disabled=" + disabled,
                    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(graph.toString().getBytes(StandardCharsets.UTF_8))));
                settings.addProperty("sea_level", -100);
                test.assertTrue(TerrainSettingsBuilder.build(tuning).get("sea_level").getAsInt() != -100,
                    "Settings builds do not share mutable templates");
                var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
                var random = RandomState.create(compiled.settings(), compiled.noises(), 1234567L);
                for (int i = 0; i < 8; i++) {
                    var point = new DensityFunction.SinglePointContext(i * 137 - 500, i * 40 - 64, i * -89);
                    test.assertTrue(Double.isFinite(random.router().finalDensity().compute(point)),
                        "Authored settings compile and sample");
                }
            }
        }
        finally {
            if (previous == null) {
                System.clearProperty("rtg.disableMountainCaves");
            }
            else {
                System.setProperty("rtg.disableMountainCaves", previous);
            }
        }

        try (var input = TerrainSettingsTest.class.getResourceAsStream("/terrain-settings-baseline.json")) {
            if (input == null) {
                throw new AssertionError("Missing generator settings baseline");
            }

            JsonObject expected = JsonParser.parseString(new String(input.readAllBytes(),
                StandardCharsets.UTF_8)).getAsJsonObject();
            test.assertTrue(hashes.size() == 2, "The complete terrain graph is checked with caves on and off");
            test.assertTrue(expected.keySet().equals(hashes.keySet()), "Terrain settings baseline coverage");
            for (String key : hashes.keySet()) {
                test.assertTrue(hashes.get(key).equals(expected.get(key)),
                    "Generator settings and function graphs remain unchanged for " + key);
            }
        }

        test.succeed();
    }

    private static GenerationSettings authoredSettings() {

        var defaults = GenerationSettings.completePreset();
        var coast = new GenerationSettings.CoastSettings(18, 49, -.23, .27);
        var tuning = defaults.withElevation(.12).withFactor(1.3).withCoast(coast);
        var ground = tuning.surface().ground().base("minecraft:grove",
            new SurfaceBook.Base("minecraft:podzol", "minecraft:dirt", 3));
        return tuning.withSurface(tuning.surface().ground(ground));
    }
}
