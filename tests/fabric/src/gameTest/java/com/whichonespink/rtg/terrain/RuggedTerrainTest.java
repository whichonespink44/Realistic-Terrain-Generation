package com.whichonespink.rtg.terrain;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

public final class RuggedTerrainTest {

    @GameTest
    public void selectiveRidgeScope(GameTestHelper test) throws Exception {

        var tuning = GenerationSettings.completePreset().withSimplex(SimplexTuning.recommended());
        var current = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var previous = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning,
            RuggedTerrainBaseline::restoreRugged);
        int changed = 0;
        int protectedSamples = 0;
        for (long seed : new long[]{4229393607241102979L, 8675309L, -7046029254386353131L}) {
            var before = RandomState.create(previous.settings(), previous.noises(), seed).sampler();
            var after = RandomState.create(current.settings(), current.noises(), seed).sampler();
            double largestChange = 0;
            double totalChange = 0;
            int affected = 0;
            for (int z = -4096; z <= 4096; z += 64) {
                for (int x = -4096; x <= 4096; x += 64) {
                    var oldSignals = TerrainSignals.sample(before, x, z);
                    var newSignals = TerrainSignals.sample(after, x, z);
                    test.assertTrue(oldSignals.equals(newSignals),
                        "Shared geography and freshwater signals stay fixed");
                    double oldHeight = TerrainQueryCache.height(before, x, z);
                    double newHeight = TerrainQueryCache.height(after, x, z);
                    test.assertTrue(Double.isFinite(newHeight), "Rugged terrain stays finite");
                    if (TerrainMasks.masks(oldSignals).get("rugged") == 0) {
                        test.assertTrue(oldHeight == newHeight, "Terrain outside the rugged mask stays fixed");
                        protectedSamples++;
                    }

                    if (oldHeight != newHeight) {
                        double delta = newHeight - oldHeight;
                        totalChange += delta;
                        largestChange = Math.max(largestChange, Math.abs(delta));
                        affected++;
                        changed++;
                    }
                }
            }

            System.out.println("RUGGED SCOPE seed=" + seed + " changed=" + affected
                + " meanDelta=" + totalChange / Math.max(1, affected) + " largestDelta=" + largestChange);
        }

        test.assertTrue(changed > 0 && protectedSamples > 0, "Both changed and protected terrain were exercised");
        test.succeed();
    }
}
