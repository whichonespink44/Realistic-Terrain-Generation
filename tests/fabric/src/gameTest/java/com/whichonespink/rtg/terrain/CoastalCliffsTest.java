package com.whichonespink.rtg.terrain;

import static com.whichonespink.rtg.generation.settings.GenerationSettings.CliffHeights.DEFAULT_MINIMUM;
import static com.whichonespink.rtg.generation.settings.GenerationSettings.CliffHeights.DEFAULT_MAXIMUM;

import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.JsonNull;
import com.mojang.serialization.JsonOps;
import com.sun.management.ThreadMXBean;

import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.generation.noise.DensityGraphMapper;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.water.CoastalCliffSurfaceRule;
import com.whichonespink.rtg.terrain.noise.CoastalCliffDensity;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;

import static com.whichonespink.rtg.terrain.TerrainExpression.blend;
import static com.whichonespink.rtg.terrain.TerrainExpression.constant;
import static com.whichonespink.rtg.terrain.TerrainExpression.signal;
import static com.whichonespink.rtg.terrain.TerrainExpression.smooth;

/**
 * Checks coastal profile bounds, river exclusions and preservation of high ground and deep water.
 * The sampled expressions exercise several coast ranges and ocean depths independently of biome labels.
 */
public final class CoastalCliffsTest {

    @GameTest
    public void shorelineCrossSection(GameTestHelper test) throws Exception {

        GenerationSettings tuning;
        try (var input = CoastalCliffsTest.class.getResourceAsStream("/coastal-cliff-terrain.json")) {
            if (input == null) {
                throw new IllegalStateException("Missing coastal terrain fixture");
            }

            tuning = new Gson().fromJson(new String(input.readAllBytes(), StandardCharsets.UTF_8),
                GenerationSettings.class);
        }

        String fixture = System.getProperty("rtg.coastalFixture");
        if (fixture != null) {
            tuning = new Gson().fromJson(Files.readString(Path.of(fixture)), GenerationSettings.class);
        }

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        TerrainCompilation baseline;
        try (var comparison = new CoastalCliffBaseline()) {
            baseline = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        }

        var before = RandomState.create(baseline.settings(), baseline.noises(), 4229393607241102979L);
        int baselineEntries = preparation(before);
        int activeEntries = preparation(random);
        test.assertTrue(activeEntries <= baselineEntries * 1.1 + 128,
            "Cliff preparation adds a small selector rather than copies of the full height graph");
        var source = test.getLevel().getChunkSource().getGenerator().getBiomeSource();
        var generator = new NoiseBasedChunkGenerator(source, Holder.direct(compiled.settings()));
        int shore = 0;
        int shoreHeight = 0;
        int upperHeight = 0;
        for (int x = 850; x >= 600; x -= 2) {
            int height = generator.getBaseHeight(x, -1752, Heightmap.Types.OCEAN_FLOOR_WG,
                test.getLevel(), random) - 1;
            if (shore == 0 && height >= 63) {
                shore = x;
                shoreHeight = height;
            }

            if (shore != 0 && x == shore - 24) {
                upperHeight = height;
                break;
            }
        }

        test.assertTrue(
            shore != 0 && upperHeight - shoreHeight >= 6 && upperHeight <= 63 + tuning.coast().cliffs().maximum(),
            "The coastal section has a modest ledge rather than a mountain-height wall");
        System.out.println("CLIFF CROSS SECTION x=" + shore + " z=-1752 shoreY=" + shoreHeight
            + " upperY=" + upperHeight + " inlandDistance=24 fixture=" + (fixture != null));
        test.succeed();
    }

    @GameTest
    public void compiledCoasts(GameTestHelper test) throws Exception {

        var tuning = GenerationSettings.completePreset();
        var active = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        TerrainCompilation baseline;
        try (var comparison = new CoastalCliffBaseline()) {
            baseline = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        }

        for (long seed : new long[]{4229393607241102979L, 1234567L, -7654321L}) {
            var before = RandomState.create(baseline.settings(), baseline.noises(), seed).sampler();
            var after = RandomState.create(active.settings(), active.noises(), seed).sampler();
            int changes = 0;
            double lowLedge = DEFAULT_MAXIMUM;
            double highLedge = DEFAULT_MINIMUM;
            double largest = 0;
            int bestX = 0, bestZ = 0;
            for (int z = -8192; z <= 8192; z += 256) {
                for (int x = -8192; x <= 8192; x += 256) {
                    double original = TerrainQueryCache.height(before, x, z);
                    double height = TerrainQueryCache.height(after, x, z);
                    test.assertTrue(Double.isFinite(
                            height) && height >= original - 1e-8 && height - original <= tuning.coast().cliffs().maximum() + 1 + 1e-8,
                        "Compiled cliffs stay finite, never lower terrain and respect the configured lift bound");
                    var signals = TerrainSignals.sample(after, x, z);
                    if (signals.c() <= tuning.coast().oceanAt() || signals.c() >= tuning.coast().landAt()
                        || Math.abs(signals.river()) <= .18) {
                        test.assertTrue(Math.abs(height - original) < 1e-8,
                            "Compiled deep oceans, inland terrain and river corridors are preserved");
                    }

                    if (height - original > .01) {
                        changes++;
                        double ledge = CoastalCliffDensity.ledgeHeight(signals.w());
                        lowLedge = Math.min(lowLedge, ledge);
                        highLedge = Math.max(highLedge, ledge);
                    }

                    if (height - original > largest) {
                        largest = height - original;
                        bestX = x;
                        bestZ = z;
                    }
                }
            }

            test.assertTrue(highLedge - lowLedge > 4, "Changed coast samples include varied ledge targets");
            test.assertTrue(changes > 0, "Each sampled seed contains changed coasts");
            System.out.println("COASTAL CLIFFS seed=" + seed + " changed=" + changes
                + " ledgeRange=" + lowLedge + ".." + highLedge + " largestRise=" + largest + " at=" + bestX + "," + bestZ);
        }

        test.succeed();
    }

    @GameTest
    public void boundedProfiles(GameTestHelper test) {

        for (double oceanAt : new double[]{-.4, -.19, -.12}) {
            for (double landAt : new double[]{.02, .18, .5}) {
                for (double sea : new double[]{-10, 34, 54, 62}) {
                    for (double inland : new double[]{65, 80, 90, 115, 160}) {
                        var land = smooth(oceanAt, landAt, signal("c"));
                        var original = blend(constant(sea), constant(inland), land);
                        var cliffs = CoastalCliffs.shape(constant(sea), constant(inland), land, oceanAt, landAt, 63);
                        boolean raised = false;
                        for (int step = 0; step <= 100; step++) {
                            double c = oceanAt + (landAt - oceanAt) * step / 100;
                            var signals = new TerrainSignals(c, -.3, 0, 0, .5, .6, 0);
                            double before = original.eval(signals);
                            double after = cliffs.eval(signals);
                            test.assertTrue(
                                after >= before - 1e-10 && after <= Math.max(before, (63 + DEFAULT_MAXIMUM)) + 1e-10,
                                "Cliffs never lower terrain or lift it above the bounded ledge");
                            if (before <= 62 || before >= (63 + DEFAULT_MAXIMUM) || step == 0 || step == 100) {
                                test.assertTrue(after == before,
                                    "Deep water, high ground and coast endpoints stay unchanged");
                            }

                            raised |= after > before + 1;
                            var river = new TerrainSignals(c, -.3, 0, 0, .5, .1, 0);
                            test.assertTrue(cliffs.eval(river) == original.eval(river),
                                "River mouths retain their profile");
                        }

                        test.assertTrue(raised, "Eligible coasts gain a bounded cliff approach");
                    }
                }
            }
        }

        test.assertTrue(!CoastalCliffs.surfaceCandidate(new TerrainSignals(0, -.3, 0, 0, .5, .1, 0),
            -.19, .18), "River corridors do not receive cliff paint");
        test.assertTrue(!CoastalCliffs.surfaceCandidate(new TerrainSignals(.4, -.3, 0, 0, .5, .6, 0),
            -.19, .18), "Inland terrain does not receive coastal paint");
        test.succeed();
    }

    private static DensityFunction identity(DensityFunction function) {

        return function;
    }

    private static int preparation(RandomState random) {

        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long allocation = bean.getCurrentThreadAllocatedBytes();
        long start = System.nanoTime();
        try (var mapper = new DensityGraphMapper(CoastalCliffsTest::identity, true, true)) {
            random.router().mapAll(mapper);
            System.out.println("CLIFF PREPARATION entries=" + mapper.preparedEntries()
                + " splines=" + mapper.splineEntries() + " allocated="
                + (bean.getCurrentThreadAllocatedBytes() - allocation)
                + " elapsedMs=" + (System.nanoTime() - start) / 1_000_000.0);
            return mapper.preparedEntries();
        }
    }

    @GameTest
    public void boundedDensity(GameTestHelper test) {

        for (double seaLevel : new double[]{-1, 63, 127}) {
            for (double strength : new double[]{0, .25, .5, 1}) {
                for (double variation : new double[]{-1, -.6, -.3, 0, .3, .6, 1}) {
                    double previous = Double.NEGATIVE_INFINITY;
                    for (int step = -80; step <= 256; step++) {
                        double original = seaLevel + step * .25;
                        double height = CoastalCliffDensity.height(original, strength, variation, seaLevel);
                        test.assertTrue(height >= original && height <= Math.max(original,
                                seaLevel + DEFAULT_MAXIMUM),
                            "Coastal lift stays inside its sea-relative band");
                        test.assertTrue(height >= previous,
                            "A fixed coastal selector cannot turn rising ground into a ridge and trench");
                        if (original <= seaLevel - 1 || original >= seaLevel + DEFAULT_MAXIMUM || strength == 0) {
                            test.assertTrue(height == original, "Outside the active band the original height is exact");
                        }

                        previous = height;
                    }
                }
            }
        }

        for (double[] bounds : new double[][]{{0, 0}, {8, 20}, {13, 25}, {30, 30}, {40, 64}}) {
            for (double signal : new double[]{-.6, 0, .6}) {
                double expected = bounds[0] + (bounds[1] - bounds[0]) * (signal + .6) / 1.2;
                double actual = CoastalCliffDensity.height(66, 1, signal, 63, bounds[0], bounds[1]);
                test.assertTrue(Math.abs(actual - Math.max(66, 63 + expected)) < 1e-10,
                    "Custom target ranges preserve variation and never lower existing ground");
                var nativeDensity = new CoastalCliffDensity(DensityFunctions.constant(66),
                    DensityFunctions.constant(1), DensityFunctions.constant(signal), 63, bounds[0], bounds[1]);
                var encoded = CoastalCliffDensity.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE,
                    nativeDensity).getOrThrow();
                var decoded = CoastalCliffDensity.MAP_CODEC.codec().parse(JsonOps.INSTANCE,
                    encoded).getOrThrow();
                test.assertTrue(decoded.compute(new DensityFunction.SinglePointContext(0, 0, 0)) == actual,
                    "Native density codec preserves authored cliff heights");
                test.assertTrue(decoded.maxValue() == Math.max(66, 63 + bounds[1]), "Custom native density bound");
            }
        }

        var heights = new GenerationSettings.CliffHeights(8, 36);
        var expression = CoastalCliffs.shape(constant(66), constant(66), constant(.5), -.19, .18, 63, heights);
        var expressionJson = expression.json().getAsJsonObject();
        test.assertTrue(expressionJson.get("minimum_height").getAsDouble() == 8
                && expressionJson.get("maximum_height").getAsDouble() == 36,
            "Terrain expression exports the authored range");
        var coast = GenerationSettings.CoastSettings.defaults().withCliffs(heights);
        var surfaceJson = CoastalCliffSurfaceRule.prepend(JsonNull.INSTANCE, 63, coast).getAsJsonObject()
            .getAsJsonArray("sequence").get(0);
        var surface = CoastalCliffSurfaceRule.CODEC.codec().parse(JsonOps.INSTANCE, surfaceJson).getOrThrow();
        test.assertTrue(surface.maximumHeight() == 36, "Surface ceiling follows the authored maximum");

        var original = new CountingDensity(66);
        var strength = new CountingDensity(1);
        var variation = new CountingDensity(1);
        var density = new CoastalCliffDensity(original, strength, variation, 63);
        var context = new DensityFunction.SinglePointContext(0, 0, 0);
        test.assertTrue(Math.abs(density.compute(
                context) - (63 + DEFAULT_MAXIMUM)) < 1e-10 && original.calls == 1 && strength.calls == 1 && variation.calls == 1,
            "The ledge evaluates each child once");
        for (double value : new double[]{-64, 62, (63 + DEFAULT_MAXIMUM), 200}) {
            original.value = value;
            original.calls = 0;
            strength.calls = 0;
            variation.calls = 0;
            test.assertTrue(
                density.compute(context) == value && original.calls == 1 && strength.calls == 0 && variation.calls == 0,
                "Outside the cliff band no selector sampling is needed");
        }

        original.value = 66;
        strength.value = 0;
        variation.calls = 0;
        test.assertTrue(density.compute(context) == 66 && variation.calls == 0,
            "Unselected coasts don't sample height variation");
        for (double signal : new double[]{-.6, 0, .6}) {
            double expected = DEFAULT_MINIMUM
                + (DEFAULT_MAXIMUM - DEFAULT_MINIMUM) * (signal + .6) / 1.2;
            test.assertTrue(Math.abs(CoastalCliffDensity.height(66, 1, signal, 63) - (63 + expected)) < 1e-10,
                "Fully selected coasts can have low, middle and high ledges");
        }

        test.succeed();
    }

    private static final class CountingDensity implements DensityFunction.SimpleFunction {

        private double value;
        private int calls;

        private CountingDensity(double value) {

            this.value = value;
        }

        @Override
        public double compute(FunctionContext context) {

            calls++;
            return value;
        }

        @Override
        public double minValue() {

            return -1000;
        }

        @Override
        public double maxValue() {

            return 1000;
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {

            throw new UnsupportedOperationException("Counting fixture isn't serializable");
        }
    }

}
