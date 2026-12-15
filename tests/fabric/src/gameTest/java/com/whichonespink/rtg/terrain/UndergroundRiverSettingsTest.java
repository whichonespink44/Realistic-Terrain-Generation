package com.whichonespink.rtg.terrain;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.config.CreationSettings;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Checks saved switches, legacy defaults and coordinated removal of the underground river graph.
 */
public final class UndergroundRiverSettingsTest {

    @GameTest
    public void savedChoices(GameTestHelper test) throws Exception {

        var gson = new Gson();
        var legacy = gson.fromJson("""
            {"singleBiome":false,"biome":"forest"}
            """, WorldLayoutSettings.class);
        test.assertTrue(legacy.undergroundRivers().equals(UndergroundRiverSettings.defaults()),
            "Old authoring files retain the accepted defaults");
        var oldCreation = JsonParser.parseString("""
            {"biome_region_size":1,"continental_size":1,"land_ocean_balance":0,"river_spacing":1}
            """);
        test.assertTrue(CreationSettings.CODEC.parse(JsonOps.INSTANCE, oldCreation).getOrThrow().undergroundRivers(),
            "Old world codecs enable underground rivers");
        var choices = new CreationSettings(1, 1, 0, 1, false);
        var encoded = CreationSettings.CODEC.encodeStart(JsonOps.INSTANCE, choices).getOrThrow();
        test.assertTrue(CreationSettings.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().equals(choices),
            "Saved world codec retains false");
        var authored = legacy.withUndergroundRivers(legacy.undergroundRivers().withLighting(.2, 4, 9, 12));
        var selected = choices.apply(authored);
        test.assertTrue(!selected.undergroundRivers().enabled()
                && selected.undergroundRivers().vineAbundance() == .2,
            "Creation choice preserves detailed authoring");
        test.assertTrue(gson.fromJson(gson.toJson(selected), WorldLayoutSettings.class).equals(selected),
            "Creation snapshot survives JSON save and reload");
        test.assertTrue(selected.withLandBias(.1).withRiverSpread(1)
                .withClimateBreadth(1.2).withContinentalBreadth(1.3).undergroundRivers()
                .equals(selected.undergroundRivers()),
            "Other world edits preserve underground settings");
        var enabled = GenerationSettings.completePreset();
        var disabled = enabled.withWorld(enabled.world().withUndergroundRivers(
            enabled.world().undergroundRivers().withEnabled(false)));
        String previous = System.getProperty("rtg.disableRiverTunnels");
        try {
            System.clearProperty("rtg.disableRiverTunnels");
            var on = TerrainSettingsBuilder.build(enabled);
            var off = TerrainSettingsBuilder.build(disabled);
            var offFunctions = TerrainFunctions.build(disabled);
            test.assertTrue(!on.equals(off), "The switch changes the generator graph");
            var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), disabled);
            var sampler = RandomState.create(compiled.settings(), compiled.noises(), 1234).sampler();
            var routing = RiverRouting.find(sampler.weirdness());
            test.assertTrue(routing != null
                    && routing.passage().minValue() >= 0 && routing.passageWater().minValue() >= 0,
                "Disabled routing removes carving, water and downstream eligibility");
            System.setProperty("rtg.disableRiverTunnels", "true");
            test.assertTrue(off.equals(TerrainSettingsBuilder.build(enabled))
                    && offFunctions.equals(TerrainFunctions.build(enabled)),
                "Per-world off matches the existing diagnostic-off terrain path");
        }
        finally {
            if (previous == null) {
                System.clearProperty("rtg.disableRiverTunnels");
            }
            else {
                System.setProperty("rtg.disableRiverTunnels", previous);
            }
        }

        test.succeed();
    }
}
