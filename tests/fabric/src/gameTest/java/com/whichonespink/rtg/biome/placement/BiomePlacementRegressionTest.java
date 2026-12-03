package com.whichonespink.rtg.biome.placement;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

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
import com.whichonespink.rtg.terrain.CoastalCliffBaseline;
import com.whichonespink.rtg.terrain.RuggedTerrainBaseline;
import com.whichonespink.rtg.terrain.RiverNetworkBaseline;
import com.whichonespink.rtg.terrain.RiverTunnelBaseline;
import com.whichonespink.rtg.terrain.TerrainCompilation;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Runs biome-placement regression checks using compiled terrain and fixed seeds.
 *
 * <p>Choice and diagnostic-trace digests protect sampled results across heights, arid modes and
 * sampler changes. Warm-cache comparisons and targeted fixtures check selection flags and cache
 * lifetimes. The test also invokes the region-specific placement suites.</p>
 *
 * <p>These checks protect decisions at the sampled coordinates. They don't assess how a generated
 * landscape looks in-game.</p>
 *
 * <p>Vanilla fingerprints retain the original baseline. BOP fingerprints were captured before the
 * multiloader restructure with the dependency versions pinned in gradle/bop-audit.gradle.</p>
 */
public final class BiomePlacementRegressionTest {

    @GameTest
    public void placementQueries(GameTestHelper test) throws Exception {

        var choices = MessageDigest.getInstance("SHA-256");
        var traces = MessageDigest.getInstance("SHA-256");
        TerrainCompilation compiled;
        try (var baseline = new CoastalCliffBaseline(); var rivers = new RiverTunnelBaseline()) {
            compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
                GenerationSettings.completePreset(), RuggedTerrainBaseline::restore);
        }

        var first = RiverNetworkBaseline.restore(
            RandomState.create(compiled.settings(), compiled.noises(), 1234567L).sampler(), 1234567L);
        var second = RiverNetworkBaseline.restore(
            RandomState.create(compiled.settings(), compiled.noises(), -7654321L).sampler(), -7654321L);
        var placement = new BiomePlacement();
        for (var sampler : new Climate.Sampler[]{first, second, first}) {
            for (boolean arid : new boolean[]{false, true}) {
                for (int x = -1024; x <= 1024; x += 256) {
                    for (int z = -1024; z <= 1024; z += 256) {
                        for (int y : new int[]{-32, 64, 128, 320}) {
                            var original = placement.chooseOriginal(sampler, x, y, z, arid);
                            var selected = placement.choose(sampler, x, y, z, arid);
                            update(choices, signature(original));
                            update(choices, signature(selected));
                            test.assertTrue(selected.equals(placement.choose(sampler, x, y, z, arid)),
                                "Warm placement returns the same biome, family and reason");
                        }
                    }
                }

                for (int x : new int[]{-512, 0, 512}) {
                    String report = trace(sampler, x, 128, -x, arid);
                    update(traces, report);
                    test.assertTrue(report.equals(trace(sampler, x, 128, -x, arid)),
                        "Fresh diagnostic pipelines replay identical events");
                    var fresh = new BiomePlacement();
                    test.assertTrue(placement.choose(sampler, x, 128, -x, arid)
                        .equals(fresh.choose(sampler, x, 128, -x, arid)), "Sampler changes retain fresh results");
                }
            }
        }

        boolean bop = FabricLoader.getInstance().isModLoaded("biomesoplenty");
        String placementChoices = HexFormat.of().formatHex(choices.digest());
        String placementTraces = HexFormat.of().formatHex(traces.digest());

        String expectedPlacementChoices;
        if (bop) {
            expectedPlacementChoices = "326b53d4a5e52450ba127d5fb7132756ca3727d5cc3509cf2782caf71bf7a815";
        }
        else {
            expectedPlacementChoices = "3c73c4c32046c1a18fede777951538d73a497c45e71ed14469e3f9e7b96e8fc0";
        }

        test.assertTrue(placementChoices.equals(expectedPlacementChoices),
            "Placement biomes, families and reasons match the baseline for the installed mod set (BOP="
                + bop + "): " + placementChoices);
        String expectedPlacementTraces;
        if (bop) {
            expectedPlacementTraces = "9185c683d93c539ee050dc8a3f6654b984517c2e41a96c2e8e96d38d61e6c9d5";
        }
        else {
            expectedPlacementTraces = "f46e9e38cfbf0cc260ee355042b2d70657637da8d99da9b4a524b1ef5a96e55a";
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

    private static void selectionModes(GameTestHelper test) {

        var selection = new InitialBiomeSelection();
        var shore = new TerrainSignals(.5, 0, 0, 0, .5, .5, 0);
        for (double height : new double[]{63, 65, 69}) {
            var ordinary = selection.choose(shore, height, 320);
            var probe = selection.classifySurfaceForProbe(shore, height);
            test.assertTrue(!ordinary.family().equals("C"), "Default selection does not assume a connected coast");
            test.assertTrue(probe.family().equals("C"), "Probe selection retains potential shore terrain");
            test.assertTrue(ordinary.equals(selection.choose(shore, height, 320, false, false, false, true, false)),
                "Default selection retains all original flags");
            test.assertTrue(probe.equals(selection.choose(shore, height, 320, false, true, false, true, false)),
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

    private static String trace(Climate.Sampler sampler, int x, int y, int z, boolean arid) {

        var trace = new PlacementTrace(x, z);
        var placement = new BiomePlacement(PlacementDefinitions.baseline(), trace);
        trace.add("initial_choice", "choice", placement.chooseOriginal(sampler, x, y, z, arid));
        return trace.finish(placement.choose(sampler, x, y, z, arid)).toString();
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
            placement.chooseOriginal(sampler, x, 320, 0, false);
        }

        test.assertTrue(((Map<?, ?>) field(cache, "shores")).size() == 1, "Shore cache clears at capacity");

        // Seed the remaining decision caches to check their shared sampler reset even on dry land.
        for (String name : new String[]{"openBanks", "wetlandPockets", "inlandChannels"}) {
            @SuppressWarnings("unchecked")
            var decisions = (Map<Long, Boolean>) field(cache, name);
            decisions.put(0L, Boolean.TRUE);
        }

        var otherSampler = constantSampler(-.5);
        point.invoke(queries, otherSampler, 0, 0);
        for (String name : new String[]{"shores", "openBanks", "wetlandPockets", "inlandChannels"}) {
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
