package com.whichonespink.rtg.surface;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.google.gson.JsonParser;

import net.minecraft.gametest.framework.GameTestHelper;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.BaselineGenerationTest;
import com.whichonespink.rtg.surface.TerrestrialSurface.Mode;
import com.whichonespink.rtg.terrain.TerrainResources;

public final class TerrestrialMigrationTest {

    @GameTest
    public void nativeSurfaceDelegation(GameTestHelper test) throws IOException {

        var expected = TerrainResources.read("noise-settings").get("surface_rule");
        try (var stream = TerrestrialMigrationTest.class.getResourceAsStream(
            "/data/rtg/worldgen/noise_settings/baseline_v1/terrain.json")) {
            if (stream == null) {
                throw new IOException("Missing generated terrain");
            }

            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            var rule = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("surface_rule");

            // Coastal and ocean rules take precedence before the terrestrial delegate.
            while ("minecraft:sequence".equals(rule.get("type").getAsString())) {
                var sequence = rule.getAsJsonArray("sequence");
                rule = sequence.get(sequence.size() - 1).getAsJsonObject();
            }

            test.assertTrue("rtg:biome_surface".equals(rule.get("type").getAsString()), "Missing terrestrial rule");
            test.assertTrue(!rule.has("fallback") && expected.equals(rule.get("normal")),
                "Terrestrial treatments must delegate directly to the untouched native surface");
        }

        test.succeed();
    }

    @GameTest
    public void migratedBiomesUseAuthoredSurfaces(GameTestHelper test) throws IOException {

        var surface = BaselineGenerationTest.approvedSettings().surface();
        for (String name : List.of("windswept_hills", "windswept_gravelly_hills", "windswept_forest",
            "windswept_savanna", "stony_peaks", "jagged_peaks", "frozen_peaks", "snowy_slopes",
            "snowy_plains", "ice_spikes", "stony_shore", "grove", "badlands", "eroded_badlands", "wooded_badlands")) {
            String biome = "minecraft:" + name;
            var features = surface.ground().features(biome);
            test.assertTrue(features.treatment().mode() == Mode.REPLACE, biome + " owns its surface");
        }

        var snow = surface.ground().steppedSnow();
        for (String biome : List.of("minecraft:snowy_plains", "minecraft:snowy_slopes")) {
            test.assertTrue(Boolean.TRUE.equals(snow.get(biome)), biome + " explicitly enables stepped snow");
            test.assertTrue(!SurfaceBook.empty().steppedSnow(biome), "No implicit snow for " + biome);
        }

        test.assertTrue(Boolean.FALSE.equals(snow.get("minecraft:jagged_peaks")), "Keep the Jagged Peaks opt-out");
        test.succeed();
    }
}
