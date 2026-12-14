package com.whichonespink.rtg.biome.placement;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.RandomState;

import com.whichonespink.rtg.biome.placement.cave.CavePlacementTest;
import com.whichonespink.rtg.biome.placement.cold.ColdPlacementTest;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.hotdry.HotDryPlacementTest;
import com.whichonespink.rtg.biome.placement.maritime.MaritimeVariantsTest;
import com.whichonespink.rtg.biome.placement.tropical.TropicalPlacementTest;
import com.whichonespink.rtg.biome.placement.upland.GroveContinuityTest;
import com.whichonespink.rtg.biome.placement.upland.MountainContinuationTest;
import com.whichonespink.rtg.biome.placement.upland.UplandTerrainQueriesTest;
import com.whichonespink.rtg.biome.placement.volcanic.VolcanicPlacementTest;
import com.whichonespink.rtg.biome.placement.wetland.WetlandPlacementTest;
import com.whichonespink.rtg.biome.placement.woodland.WoodlandPlacementTest;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.terrain.TerrainCompilation;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Runs biome-placement regression checks using compiled terrain and fixed seeds.
 *
 * <p>Choice and diagnostic-trace digests protect sampled results across heights and
 * sampler changes. Warm-cache comparisons and targeted fixtures check selection flags and cache
 * lifetimes. The test also invokes the region-specific placement suites.</p>
 *
 * <p>These checks protect decisions at the sampled coordinates. They don't assess how a generated
 * landscape looks in-game.</p>
 *
 * <p>The BOP run uses the versions pinned in gradle/bop-audit.gradle.</p>
 */
public final class BiomePlacementRegressionTest {

    @GameTest
    public void placementQueries(GameTestHelper test) throws Exception {

        var choices = MessageDigest.getInstance("SHA-256");
        var traces = MessageDigest.getInstance("SHA-256");
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        var first = RandomState.create(compiled.settings(), compiled.noises(), 1234567L).sampler();
        var second = RandomState.create(compiled.settings(), compiled.noises(), -7654321L).sampler();
        var placement = new BiomePlacement();
        for (var sampler : new Climate.Sampler[] { first, second, first }) {

            for (int x = -1024; x <= 1024; x += 256) {
                for (int z = -1024; z <= 1024; z += 256) {
                    for (int y : new int[] { -32, 64, 128, 320 }) {
                        var original = placement.chooseOriginal(sampler, x, y, z);
                        var selected = placement.choose(sampler, x, y, z);
                        update(choices, signature(original));
                        update(choices, signature(selected));
                        test.assertTrue(selected.equals(placement.choose(sampler, x, y, z)),
                            "Warm placement returns the same biome, family and reason");
                    }
                }
            }

            for (int x : new int[] { -512, 0, 512 }) {
                String report = trace(sampler, x, 128, -x).toString();
                update(traces, report);
                test.assertTrue(report.equals(trace(sampler, x, 128, -x).toString()),
                    "Fresh diagnostic pipelines replay identical events");
                var fresh = new BiomePlacement();
                test.assertTrue(placement.choose(sampler, x, 128, -x)
                    .equals(fresh.choose(sampler, x, 128, -x)), "Sampler changes retain fresh results");
            }
        }

        boolean bop = FabricLoader.getInstance().isModLoaded("biomesoplenty");
        checkForestTrace(test, placement, first, bop, traces);
        String placementChoices = HexFormat.of().formatHex(choices.digest());
        String placementTraces = HexFormat.of().formatHex(traces.digest());

        String expectedPlacementChoices;
        if (bop) {
            expectedPlacementChoices = "4f171fdb1b107250803804de47dcbcfba0b91f7ab7932db62b7b8f383104962d";
        }
        else {
            expectedPlacementChoices = "46c0f949d66c1fde14b83abe41b3beb50a3c1347d81633ec6196809dff6298ee";
        }

        test.assertTrue(placementChoices.equals(expectedPlacementChoices),
            "Placement biomes, families and reasons match the baseline for the installed mod set (BOP="
                + bop + "): " + placementChoices);
        String expectedPlacementTraces;
        if (bop) {
            expectedPlacementTraces = "15be773ee12923948c385e35c2cefeb64524e4e6e4cb77868bdc9a5db1f60e78";
        }
        else {
            expectedPlacementTraces = "8b0e1f56b3e29e4ccd406ff5a10b2abed900f68acd884bef19dbb5c9a823088b";
        }

        test.assertTrue(placementTraces.equals(expectedPlacementTraces),
            "Diagnostic events match the baseline for the installed mod set (BOP="
                + bop + "): " + placementTraces);

        // Region fixtures use vanilla catalogues. The BOP run checks integrated choices above.
        if (!bop) {
            UplandTerrainQueriesTest.run(first, second);
            MountainContinuationTest.run(first, second);
            GroveContinuityTest.run(first);
            WoodlandPlacementTest.run(first, second);
            WetlandPlacementTest.run(first, second);
            TropicalPlacementTest.run(first, second);
            HotDryPlacementTest.run(first, second);
            ColdPlacementTest.run(first, second);
            MaritimeVariantsTest.run(first, second);
            VolcanicPlacementTest.run(first, second);
            CavePlacementTest.run(first, second);
        }

        selectionModes(test);
        cacheLifetime(test);
        BiomePlacementQueriesTest.run();
        BiomePlacementQueriesTest.directSamplerChanges();
        test.succeed();
    }

    private static void checkForestTrace(GameTestHelper test, BiomePlacement placement, Climate.Sampler sampler,
                                         boolean bop, MessageDigest traces) {

        int x = -1024;
        int y = 128;
        int z = -256;
        String expected = bop ? "biomesoplenty:seasonal_forest" : "old_growth_pine_taiga";
        var selected = placement.choose(sampler, x, y, z);
        test.assertTrue(expected.equals(selected.biome()), "Expected " + expected + ", got " + selected.biome());

        var report = trace(sampler, x, y, z);
        String traced = report.getAsJsonObject("final_choice").get("biome").getAsString();
        test.assertTrue(expected.equals(traced), "Expected " + expected + " in the forest trace, got " + traced);
        String events = report.toString();
        test.assertTrue(events.equals(trace(sampler, x, y, z).toString()), "Forest trace replays the same events");
        update(traces, events);
    }

    private static void selectionModes(GameTestHelper test) {

        var selection = new InitialBiomeSelection();
        var shore = new TerrainSignals(.5, 0, 0, 0, .5, .5, 0);
        for (double height : new double[] { 63, 65, 69 }) {
            var ordinary = selection.choose(shore, height, 320);
            var probe = selection.classifySurfaceForProbe(shore, height);
            test.assertTrue(!ordinary.family().equals("C"), "Default selection does not assume a connected coast");
            test.assertTrue(probe.family().equals("C"), "Probe selection retains potential shore terrain");
            test.assertTrue(ordinary.equals(selection.choose(shore, height, 320, false, false, true, false)),
                "Default selection retains all original flags");
            test.assertTrue(probe.equals(selection.choose(shore, height, 320, true, false, true, false)),
                "Probe selection retains all original flags");
        }

        var covered = new TerrainSignals(.5, 0, 0, .8, .5, .5, 0);
        test.assertTrue(selection.choose(covered, 100, 0).biome().equals("lush_caves"),
            "Default selection still uses the caller's height for cave eligibility");
        test.assertTrue(!selection.classifySurfaceForProbe(covered, 100).family().equals("V"),
            "Surface probes bypass underground selection");
    }

    // Keep the recorded baseline independent of the result record's Java name.
    private static String signature(BiomeChoice choice) {

        return "Choice[biome=" + choice.biome() + ", family=" + choice.family() + ", reason=" + choice.reason() + "]";
    }

    private static JsonObject trace(Climate.Sampler sampler, int x, int y, int z) {

        var trace = new PlacementTrace(x, z);
        var placement = new BiomePlacement(PlacementDefinitions.baseline(), trace);
        trace.add("initial_choice", "choice", placement.chooseOriginal(sampler, x, y, z));
        return trace.finish(placement.choose(sampler, x, y, z));
    }

    private static Climate.Sampler constantSampler(double depth) {

        var zero = DensityFunctions.constant(0);
        return new Climate.Sampler(zero, zero, DensityFunctions.constant(.5), zero,
            DensityFunctions.constant(depth), DensityFunctions.constant(.5), List.of());
    }

    private static void cacheLifetime(GameTestHelper test) throws Exception {

        var placement = new BiomePlacement();
        Object queries = queryOwner(placement);
        Method point = queries.getClass().getDeclaredMethod("point", Climate.Sampler.class, int.class, int.class);
        point.setAccessible(true);
        var sampler = constantSampler(0);
        Object first = point.invoke(queries, sampler, 0, 0);
        test.assertTrue(first == point.invoke(queries, sampler, 0, 0), "Point samples are reused");
        for (int x = 1; x < 8192; x++) {
            point.invoke(queries, sampler, x, 0);
        }

        test.assertTrue(first == point.invoke(queries, sampler, 0, 0), "Point cache retains 8192 entries");
        point.invoke(queries, sampler, 8192, 0);
        test.assertTrue(first != point.invoke(queries, sampler, 0, 0), "Point eviction is FIFO, not LRU");
        Object cache = ((ThreadLocal<?>) field(queries, "local")).get();
        test.assertTrue(((Map<?, ?>) field(cache, "points")).size() == 8192, "Point cache remains bounded");
        for (int x = 0; x < 8193; x++) {
            placement.chooseOriginal(sampler, x, 320, 0);
        }

        test.assertTrue(((Map<?, ?>) field(cache, "shores")).size() == 1, "Shore cache clears at capacity");

        // Seed the remaining decision caches to check their shared sampler reset even on dry land.
        for (String name : new String[] { "openBanks", "wetlandPockets", "inlandChannels" }) {
            @SuppressWarnings("unchecked")
            var decisions = (Map<Long, Boolean>) field(cache, name);
            decisions.put(0L, Boolean.TRUE);
        }

        var otherSampler = constantSampler(-.5);
        point.invoke(queries, otherSampler, 0, 0);
        for (String name : new String[] { "shores", "openBanks", "wetlandPockets", "inlandChannels" }) {
            test.assertTrue(((Map<?, ?>) field(cache, name)).isEmpty(), "Sampler change clears " + name);
        }

        test.assertTrue(((Map<?, ?>) field(cache, "points")).size() == 1, "Sampler change clears point samples");
        Object otherQueries = queryOwner(new BiomePlacement());
        test.assertTrue(((ThreadLocal<?>) field(otherQueries, "local")).get() != cache,
            "Placement instances own separate caches");
        Object[] workerCache = new Object[1];
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {

                try {
                    workerCache[0] = ((ThreadLocal<?>) field(queries, "local")).get();
                }
                catch (ReflectiveOperationException error) {
                    workerCache[0] = error;
                }
            }
        });
        worker.start();
        worker.join();
        test.assertTrue(workerCache[0] != null && workerCache[0] != cache
            && !(workerCache[0] instanceof Exception), "Workers own separate caches");
    }

    private static Object queryOwner(BiomePlacement placement) throws ReflectiveOperationException {

        return field(placement, "queries");
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {

        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private static void update(MessageDigest digest, String value) {

        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }
}
