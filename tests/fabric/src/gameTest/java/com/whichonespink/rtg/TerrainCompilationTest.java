package com.whichonespink.rtg;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Compiles the terrain presets against the GameTest server's registries.
 *
 * <p>Creates a seeded RandomState for each compiled result and samples final density to catch unresolved resources
 * or non-finite values. This checks compilation and sampling, not the appearance of generated terrain.
 */
public final class TerrainCompilationTest {

    @GameTest
    public void compileAuthoredTerrain(GameTestHelper test) throws Exception {

        GenerationSettings[] presets = {GenerationSettings.completePreset(), GenerationSettings.customTerrainPreset(),
            GenerationSettings.profilesPreset(), GenerationSettings.rollingHills(), GenerationSettings.defaults()};
        for (GenerationSettings tuning : presets) {
            var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
            var random = RandomState.create(compiled.settings(), compiled.noises(), 1234567L);
            for (int i = 0; i < 32; i++) {
                var point = new DensityFunction.SinglePointContext(i * 137 - 2000, i * 10 - 64, i * -89 + 1000);
                test.assertTrue(Double.isFinite(random.router().finalDensity().compute(point)),
                    "Compiled authoring produces finite terrain density");
            }
        }

        test.succeed();
    }
}
