package com.whichonespink.rtg;

import com.whichonespink.rtg.client.SnowLighting;

import net.caffeinemc.mods.sodium.client.model.light.data.QuadLightData;
import net.caffeinemc.mods.sodium.client.model.light.data.SingleBlockLightDataCache;
import net.caffeinemc.mods.sodium.client.model.light.smooth.SmoothLightPipeline;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;

/**
 * Loaded only by client checks with Sodium installed.
 */
public final class SodiumSnowLightingTest {

    public static void run() {

        for (int layers = 1; layers <= 8; layers++) {
            var level = new SnowLightingTest.Fixture(
                Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers));
            var cache = new SingleBlockLightDataCache();
            cache.reset(BlockPos.ZERO, level);
            var quad = new ModelQuad();
            quad.setLightFace(Direction.UP);
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.setX(vertex, vertex >= 2 ? 1 : 0);
                quad.setY(vertex, layers / 8.0f);
                quad.setZ(vertex, vertex == 1 || vertex == 2 ? 1 : 0);
            }

            var baseline = new QuadLightData();
            var corrected = new QuadLightData();
            SnowLighting.enabled = false;
            new SmoothLightPipeline(cache).calculate(quad, BlockPos.ZERO, baseline, null, Direction.UP, true, false);
            SnowLighting.enabled = true;
            new SmoothLightPipeline(cache).calculate(quad, BlockPos.ZERO, corrected, null, Direction.UP, true, false);
            boolean changed = false;
            for (int vertex = 0; vertex < 4; vertex++) {
                SnowLightingTest.require(baseline.lm[vertex] == corrected.lm[vertex], "Sodium vertex light preserved");
                if (layers < 8) {
                    SnowLightingTest.require(corrected.br[vertex] == level.cardinalLighting().up(), "Sodium AO removed");
                    changed |= baseline.br[vertex] != corrected.br[vertex];
                }
                else {
                    SnowLightingTest.require(baseline.br[vertex] == corrected.br[vertex], "Sodium full snow unchanged");
                }
            }

            SnowLightingTest.require(layers == 8 || changed, "Sodium fixture exercised ambient darkening");
        }

        System.out.println("SODIUM SNOW LIGHTING PASS: transformed pipeline preserved light coordinates");
    }
}
