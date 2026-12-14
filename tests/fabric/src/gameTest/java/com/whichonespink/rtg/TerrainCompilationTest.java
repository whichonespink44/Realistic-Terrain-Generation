package com.whichonespink.rtg;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Compiles default and edited terrain against the GameTest server's registries.
 *
 * <p>Creates a seeded RandomState for each compiled result and samples final density to catch unresolved resources
 * or non-finite values. This checks compilation and sampling, not the appearance of generated terrain.
 */
public final class TerrainCompilationTest {

    @GameTest
    public void compileAuthoredTerrain(GameTestHelper test) throws Exception {

        var defaults = GenerationSettings.completePreset();
        GenerationSettings[] variants = {
            defaults, defaults.withElevation(.12), defaults.withFactor(1.3),
            defaults.withCoast(defaults.coast().withOceanFloor(18)),
            defaults.withProfile(defaults.profile().withScale(.7))
        };
        for (GenerationSettings tuning : variants) {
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
