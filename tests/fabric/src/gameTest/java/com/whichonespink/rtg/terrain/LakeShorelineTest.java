package com.whichonespink.rtg.terrain;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

/**
 * Checks that shoreline authoring stays local and retains the existing river network.
 */
public final class LakeShorelineTest {

    @GameTest
    public void shorelineScope(GameTestHelper test) throws Exception {

        var tuning = GenerationSettings.completePreset();
        var current = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var previous = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning,
            LakeShorelineBaseline::restore);
        int changed = 0;
        int unaffected = 0;
        for (long seed : new long[]{4229393607241102979L, 1234567L, -7654321L}) {
            var before = RandomState.create(previous.settings(), previous.noises(), seed).sampler();
            var after = RandomState.create(current.settings(), current.noises(), seed).sampler();
            for (int z = -3072; z <= 3072; z += 128) {
                for (int x = -3072; x <= 3072; x += 128) {
                    var oldSignals = TerrainSignals.sample(before, x, z);
                    var newSignals = TerrainSignals.sample(after, x, z);
                    test.assertTrue(oldSignals.river() == newSignals.river(), "River network stays fixed");
                    test.assertTrue(oldSignals.c() == newSignals.c() && oldSignals.e() == newSignals.e(),
                        "Broad lake eligibility stays fixed");
                    double oldHeight = TerrainQueryCache.height(before, x, z);
                    double newHeight = TerrainQueryCache.height(after, x, z);
                    test.assertTrue(Double.isFinite(newHeight), "Shoreline produces finite terrain");
                    if (TerrainMasks.lakeStrength(oldSignals) == 0 && TerrainMasks.lakeStrength(newSignals) == 0) {
                        test.assertTrue(oldHeight == newHeight, "Terrain outside lake influence stays fixed");
                        unaffected++;
                    }

                    if (oldHeight != newHeight) {
                        changed++;
                    }
                }
            }
        }

        test.assertTrue(changed > 0 && unaffected > 0, "Both affected lakes and unaffected land were sampled");
        test.succeed();
    }

    @GameTest
    public void secludedLakeScope(GameTestHelper test) throws Exception {

        var tuning = GenerationSettings.completePreset();
        var current = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var previous = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning,
            LakeShorelineBaseline::restoreAbundance);
        int expanded = 0;
        int protectedSamples = 0;
        for (long seed : new long[]{4229393607241102979L, 8675309L, -7046029254386353131L}) {
            var before = RandomState.create(previous.settings(), previous.noises(), seed).sampler();
            var after = RandomState.create(current.settings(), current.noises(), seed).sampler();
            for (int z = -4096; z <= 4096; z += 64) {
                for (int x = -4096; x <= 4096; x += 64) {
                    var oldSignals = TerrainSignals.sample(before, x, z);
                    var newSignals = TerrainSignals.sample(after, x, z);
                    test.assertTrue(oldSignals.river() == newSignals.river(), "River routes stay fixed");
                    test.assertTrue(oldSignals.c() == newSignals.c() && oldSignals.e() == newSignals.e(),
                        "Land and terrain-region eligibility stay fixed");
                    double oldLake = TerrainMasks.lakeStrength(oldSignals);
                    double newLake = TerrainMasks.lakeStrength(newSignals);
                    test.assertTrue(newLake >= oldLake, "Existing lake influence is retained");
                    double oldHeight = TerrainQueryCache.height(before, x, z);
                    double newHeight = TerrainQueryCache.height(after, x, z);
                    test.assertTrue(Double.isFinite(newHeight), "Secluded lakes produce finite terrain");
                    if (Math.abs(oldSignals.river()) <= 1.2 || oldSignals.lake() == newSignals.lake()) {
                        test.assertTrue(oldHeight == newHeight, "Protected terrain stays unchanged");
                        protectedSamples++;
                    }

                    if (oldHeight < 63) {
                        test.assertTrue(newHeight < 63, "Existing sampled water is retained");
                    }

                    if (newLake > oldLake) {
                        expanded++;
                    }
                }
            }
        }

        test.assertTrue(expanded > 0 && protectedSamples > 0, "Expanded and protected terrain were exercised");
        test.succeed();
    }
}
