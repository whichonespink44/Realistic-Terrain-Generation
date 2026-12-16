package com.whichonespink.rtg;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.Gson;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import com.whichonespink.rtg.definition.AuthoringDefinitions;
import com.whichonespink.rtg.definition.DefinitionSnapshot;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.MountainCaves;

public final class BaselineGenerationTest {

    public static GenerationSettings approvedSettings() throws IOException {

        try (var stream = BaselineGenerationTest.class.getResourceAsStream(
            "/data/rtg/baseline_v1/approved_settings.json")) {
            if (stream == null) {
                throw new IOException("Missing approved settings");
            }

            return new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8),
                GenerationSettings.class);
        }
    }

    @GameTest
    public void completeBaselineHonoursCaveSwitch(GameTestHelper test) throws Exception {

        var tuning = approvedSettings();
        test.assertTrue(tuning.simplex().enabledCount() > 0, "Approved baseline uses authored terrain profiles");
        var adapter = new AuthoringDefinitions(tuning, test.getLevel().registryAccess(), false);
        var snapshot = new DefinitionSnapshot(adapter.documents());
        var compiled = adapter.resolve(snapshot).compilation();
        test.assertTrue(compiled != null, "Complete baseline resolves restart-only generation switches");
        test.assertTrue(adapter.resolve(snapshot).compilation() == compiled, "Unchanged graph reuses compilation");
        var encoded = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(
            RegistryOps.create(JsonOps.INSTANCE, compiled.provider()), compiled.settings()).getOrThrow();
        String density = encoded.getAsJsonObject().getAsJsonObject("noise_router").get("final_density").toString();
        boolean protectedCaves = density.contains("/caves/protected") || density.contains("rtg:protected_caves");
        test.assertTrue(protectedCaves == MountainCaves.enabled(),
            "Resolved baseline honours the mountain-cave comparison switch");
        test.succeed();
    }
}
