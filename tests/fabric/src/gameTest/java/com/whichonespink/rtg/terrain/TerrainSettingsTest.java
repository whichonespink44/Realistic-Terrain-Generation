package com.whichonespink.rtg.terrain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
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
 * <p>Authored preset variants run with mountain caves enabled and disabled. The test verifies
 * independent JSON output, compiles each variant with the GameTest registries and samples finite
 * density values. It restores the diagnostic switch after checking both modes.</p>
 */
public final class TerrainSettingsTest {

    @GameTest
    public void preservedGeneratorSettings(GameTestHelper test) throws Exception {

        String cliffs = System.getProperty("rtg.disableCoastalCliffs");
        System.setProperty("rtg.disableCoastalCliffs", "true");
        String previous = System.getProperty("rtg.disableMountainCaves");
        JsonObject hashes = new JsonObject();
        try (var rivers = new RiverTunnelBaseline()) {
            for (boolean disabled : new boolean[]{false, true}) {
                System.setProperty("rtg.disableMountainCaves", Boolean.toString(disabled));
                for (var entry : variants().entrySet()) {
                    GenerationSettings tuning = entry.getValue();
                    JsonObject graph = new JsonObject();
                    var functions = TerrainFunctions.build(tuning);
                    RuggedTerrainBaseline.restore(functions);
                    for (var function : new TreeMap<>(functions).entrySet()) {
                        graph.add(function.getKey(), function.getValue());
                    }

                    JsonObject settings = TerrainSettingsBuilder.build(tuning);
                    graph.add("settings", SurfaceGraphBaseline.restore(settings, tuning.complete(), 2));
                    hashes.addProperty(entry.getKey() + "/caves_disabled=" + disabled,
                        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                            .digest(graph.toString().getBytes(StandardCharsets.UTF_8))));
                    settings.addProperty("sea_level", -100);
                    test.assertTrue(TerrainSettingsBuilder.build(tuning).get("sea_level").getAsInt() != -100,
                        "Settings builds do not share mutable templates");
                    var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning,
                        RuggedTerrainBaseline::restore);
                    var random = RandomState.create(compiled.settings(), compiled.noises(), 1234567L);
                    for (int i = 0; i < 8; i++) {
                        var point = new DensityFunction.SinglePointContext(i * 137 - 500, i * 40 - 64, i * -89);
                        test.assertTrue(Double.isFinite(random.router().finalDensity().compute(point)),
                            "Authored settings compile and sample");
                    }
                }
            }
        }
        finally {
            if (cliffs == null) {
                System.clearProperty("rtg.disableCoastalCliffs");
            }
            else {
                System.setProperty("rtg.disableCoastalCliffs", cliffs);
            }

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
            test.assertTrue(hashes.equals(expected), "Generator settings and function graphs remain unchanged");
        }

        test.succeed();
    }

    private static Map<String, GenerationSettings> variants() {

        var variants = new LinkedHashMap<String, GenerationSettings>();
        Gson gson = new Gson();
        GenerationSettings[] presets = {GenerationSettings.defaults(), GenerationSettings.rollingHills(),
            GenerationSettings.customTerrainPreset(), GenerationSettings.profilesPreset(), GenerationSettings.completePreset()};
        String[] names = {"vanilla", "hills", "base", "profiles", "complete"};
        for (int i = 0; i < presets.length; i++) {
            JsonObject json = gson.toJsonTree(presets[i]).getAsJsonObject();
            json.addProperty("elevation", .12);
            json.addProperty("factor", 1.3);
            json.addProperty("jaggedness", .7);
            json.getAsJsonObject("coast").addProperty("oceanFloor", 18);
            json.getAsJsonObject("coast").addProperty("shelfHeight", 49);
            json.getAsJsonObject("coast").addProperty("oceanAt", -.23);
            json.getAsJsonObject("coast").addProperty("landAt", .27);
            json.getAsJsonObject("hills").addProperty("coastSmoothing", .4);
            json.getAsJsonObject("hills").addProperty("coastElevation", .3);
            GenerationSettings tuning = gson.fromJson(json, GenerationSettings.class);
            var ground = tuning.surface().ground().base("minecraft:grove",
                new SurfaceBook.Base("minecraft:podzol", "minecraft:dirt", 3));
            variants.put(names[i], tuning.withSurface(tuning.surface().ground(ground)));
        }

        return variants;
    }
}
