package com.whichonespink.rtg.terrain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Checks geographic signal sampling and terrain mask boundaries.
 *
 * <p>Recording density functions verify sampling order and constructor defaults. Boundary fixtures
 * compare mask values by raw floating-point bits and a fixed digest, protecting arithmetic details
 * that can change terrain blends even when ordinary values look similar.</p>
 */
public final class TerrainMasksTest {

    @GameTest
    public void sampling(GameTestHelper test) {

        List<String> calls = new ArrayList<>();
        DensityFunction c = new Probe("c", .1, calls);
        DensityFunction e = new Probe("e", .2, calls);
        DensityFunction t = new Probe("t", .3, calls);
        DensityFunction h = new Probe("h", .4, calls);
        DensityFunction w = new Probe("w", .5, calls);
        DensityFunction unused = new Probe("unused", 0, calls);
        var sampler = new Climate.Sampler(t, h, c, e, unused, w, List.of());
        var plain = TerrainSignals.sample(sampler, -17, 33);
        test.assertTrue(plain.equals(new TerrainSignals(.1, .2, .3, .4, .5, .5, 0)),
            "Unwrapped sampling preserves values and fallbacks");
        test.assertTrue(calls.equals(List.of("w", "c", "e", "t", "h")), "Plain sampling order and count");
        calls.clear();
        var routing = new RiverRouting(w, new Probe("river", .6, calls), new Probe("lake", .7, calls));
        sampler = new Climate.Sampler(t, h, c, e, unused, routing, List.of());
        test.assertTrue(TerrainSignals.sample(sampler, -17, 33)
            .equals(new TerrainSignals(.1, .2, .3, .4, .5, .6, .7)), "Routed sampling values");
        test.assertTrue(calls.equals(List.of("w", "c", "e", "t", "h", "river", "lake")),
            "Routed sampling order and count");
        test.assertTrue(new TerrainSignals(.1, .2, .3, .4, .5).equals(plain), "Five-value defaults");
        test.assertTrue(new TerrainSignals(.1, .2, .3, .4, .5, .6)
            .equals(new TerrainSignals(.1, .2, .3, .4, .5, .6, 0)), "Six-value defaults");
        test.succeed();
    }

    @GameTest
    public void boundaries(GameTestHelper test) throws Exception {

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        double[] edges = {-.65, -.48, -.42, -.35, -.30, -.22, -.20, -.18, -.12, -.10, -.08,
            .02, .03, .04, .05, .08, .10, .12, .13, .15, .22, .24, .25, .32, .35, .4, .45,
            .46, .5, .56, .58, .80};
        for (double[] base : new double[][]{{.12, .2, .4, -.3, .5, .07, .4},
            {-.5, -.4, .2, .3, .4, .1, .5}, {0, 0, 0, 0, 0, 0, 0}}) {
            for (int axis = 0; axis < 7; axis++) {
                for (double edge : edges) {
                    for (double value : new double[]{Math.nextDown(edge), edge, Math.nextUp(edge)}) {
                        double[] v = base.clone();
                        v[axis] = value;
                        var s = new TerrainSignals(v[0], v[1], v[2], v[3], v[4], v[5], v[6]);
                        for (var entry : TerrainMasks.masks(s).entrySet()) {
                            digest.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
                            add(digest, entry.getValue());
                            test.assertTrue(Double.doubleToRawLongBits(entry.getValue())
                                    == Double.doubleToRawLongBits(TerrainMasks.mask(entry.getKey(), s)),
                                "Named and collected masks agree");
                        }

                        add(digest, TerrainMasks.majorMountain(s));
                        add(digest, TerrainMasks.aridProvince(s));
                        add(digest, TerrainMasks.aridMesa(s));
                        add(digest, TerrainMasks.lakeStrength(s));
                    }
                }
            }
        }

        // Captured from CompleteTerrain before extracting the masks.
        String actual = HexFormat.of().formatHex(digest.digest());
        test.assertTrue(actual.equals("37fbf7c63d4ebfa89db49d531e13b339ba595037507323a3f1169cc23e90214d"),
            "Mask transition outputs preserve the pre-extraction baseline");
        test.succeed();
    }

    private static void add(MessageDigest digest, double value) {

        digest.update(Long.toHexString(Double.doubleToRawLongBits(value)).getBytes(StandardCharsets.UTF_8));
        digest.update((byte) '\n');
    }

    private record Probe(String name, double value, List<String> calls) implements DensityFunction.SimpleFunction {

        @Override
        public double compute(FunctionContext context) {

            if (context.blockX() != -17 || context.blockY() != 128 || context.blockZ() != 33) {
                throw new AssertionError("Unexpected sampling coordinates");
            }

            calls.add(name);
            return value;
        }

        @Override
        public double minValue() {

            return value;
        }

        @Override
        public double maxValue() {

            return value;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Test probe is not serializable");
        }
    }
}
