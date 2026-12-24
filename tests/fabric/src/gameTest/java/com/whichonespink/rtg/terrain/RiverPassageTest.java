package com.whichonespink.rtg.terrain;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.biome.placement.BiomePlacement;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.generation.RiverPassageQueries;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;
import com.whichonespink.rtg.surface.biome.ScrollCachedBlendedJitteredBiomeSampler;
import com.whichonespink.rtg.terrain.noise.CellularRiverDensity;
import com.whichonespink.rtg.terrain.noise.RiverPassageDensity;
import com.whichonespink.rtg.terrain.sampling.TerrainQueryCache;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Checks passage clearance, vertical limits and native column sampling beneath high terrain.
 */
public final class RiverPassageTest {

    private record SampledBiomes(RtgBiomeSource source, Climate.Sampler sampler)
        implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return source.getNoiseBiome(x, y, z, sampler);
        }
    }

    @GameTest
    public void riverDistanceAvoidsIsolatedPockets(GameTestHelper test) {

        int size = 129;
        int checked = 0;
        for (long seed : new long[] { 4229393607241102979L, 1L, 987654321L }) {
            var network = new CellularRiverDensity(1200, 0, false).seeded(seed);
            double[][] distances = new double[size][size];
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    distances[z][x] = network.compute(
                        new DensityFunction.SinglePointContext(-4900 + x * 4, 128, 4400 + z * 4));
                }
            }

            for (int z = 1; z < size - 1; z++) {
                for (int x = 1; x < size - 1; x++) {
                    double distance = distances[z][x];
                    if (distance <= .03 || distance >= .65) {
                        continue;
                    }

                    boolean descending = false;
                    for (int dz = -1; dz <= 1; dz++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            descending |= distances[z + dz][x + dx] < distance;
                        }
                    }

                    test.assertTrue(descending, "River approach has a descending neighbour at "
                        + (-4900 + x * 4) + "," + (4400 + z * 4) + " for seed " + seed);
                    checked++;
                }
            }
        }

        test.assertTrue(checked > 100, "Sampled non-channel river approaches");
        test.succeed();
    }

    @GameTest
    public void mouthBiomes(GameTestHelper test) throws Exception {

        long seed = 4229393607241102979L;
        GenerationSettings tuning;
        try (var stream = RiverPassageTest.class.getResourceAsStream("/fixtures/river-mouth-terrain.json")) {
            if (stream == null) {
                throw new IllegalStateException("Missing river mouth terrain fixture");
            }

            tuning = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8),
                GenerationSettings.class);
        }

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var random = RandomState.create(compiled.settings(), compiled.noises(), seed);
        var sampler = random.sampler();
        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var source = new RtgBiomeSource(test.getLevel().getChunkSource().getGenerator().getBiomeSource(),
            Holder.direct(compiled.settings()), registry);
        source.bindPlacement(PlacementDefinitions.baseline(), registry, seed);
        var samples = new SampledBiomes(source, sampler);
        long zoomSeed = BiomeManager.obfuscateSeed(seed);
        var zoom = new ScrollCachedBlendedJitteredBiomeSampler.Multi();
        int[][] mouths = { { -1403, -1609 }, { -1329, -1833 }, { -1327, -1843 }, { -1322, -1852 },
            { -4142, -3691 }, { -3899, -3674 }, { 277, -1242 }, { 180, -1987 } };
        var generator = new NoiseBasedChunkGenerator(source, Holder.direct(compiled.settings()));
        var preview = new TerrainSampler(test.getLevel().registryAccess(), source, seed, tuning);
        int wetColumns = 0;
        for (int[] mouth : mouths) {
            int x = mouth[0];
            int z = mouth[1];
            var column = generator.getBaseColumn(x, z, test.getLevel(), random);
            boolean wet = false;
            var expected = samples.getNoiseBiome(x >> 2, 16, z >> 2).unwrapKey().orElseThrow();
            test.assertTrue(preview.biome(x, 64, z).equals(expected.identifier().toString()),
                "Preview uses the same seeded source at " + x + "," + z);
            for (int y = 61; y <= 65; y++) {
                var actual = zoom.sample(x, y, z, zoomSeed, samples);
                String name = actual.unwrapKey().orElseThrow().identifier().getPath();
                boolean river = name.equals("river") || name.equals("frozen_river");
                if (column.getBlock(y).is(Blocks.WATER) && RiverPassageQueries.freshwater(sampler, x, y, z, 63)) {
                    wet = true;
                    test.assertTrue(river, "Mouth water lost at " + x + "," + y + "," + z + ": " + name);
                }

                String expectedBiome = switch (x) {
                    case -1403 -> y == 61 ? "dripstone_caves" : "frozen_river";
                    case -1329, -1322 -> "frozen_river";
                    case -1327 -> "snowy_taiga";
                    case -4142, 277 -> "windswept_hills";
                    case -3899, 180 -> "river";
                    default -> throw new IllegalStateException("Missing river mouth snapshot for " + x);
                };
                test.assertTrue(name.equals(expectedBiome),
                    "Mouth snapshot at " + x + "," + y + "," + z + ": expected " + expectedBiome + ", got " + name);
            }

            if (wet) {
                wetColumns++;
            }

            if (TerrainQueryCache.height(sampler, x, z) <= 85) {
                test.assertTrue(!RiverPassageQueries.freshwater(sampler, x, 72, z, 63),
                    "Low mouths do not extend freshwater through the upper hillside");
            }

            test.assertTrue(!RiverPassageQueries.freshwater(sampler, x, 84, z, 63),
                "Above-passage samples cannot receive tunnel ownership");
        }

        test.assertTrue(wetColumns >= 3, "The fixture must exercise at least three submerged columns");
        test.succeed();
    }

    @GameTest
    public void passageGeometry(GameTestHelper test) throws Exception {

        for (int y = -64; y < 320; y++) {
            double value = RiverPassageDensity.shape(0, 1, 1, y, 63);
            test.assertTrue((value < 0) == (y > 55 && y < 78), "Centre passage has bounded vertical clearance");
        }

        test.assertTrue(RiverPassageDensity.shape(.08, 1, 1, 63, 63) < 0,
            "Waterline retains substantial width away from the centre");
        test.assertTrue(RiverPassageDensity.shape(.17, 1, 1, 70, 63) > 0,
            "Outside route remains solid when combined with solid terrain");
        test.assertTrue(RiverPassageDensity.shape(0, 0, 1, 70, 63) > 0, "Marine route is excluded");
        for (int step = 0; step <= 100; step++) {
            double mountain = step / 100.0;
            for (int y = 59; y <= 73; y++) {
                test.assertTrue(RiverPassageDensity.shape(.01, 1, mountain, y, 63) < 0,
                    "The transition always retains a navigable centre");
            }
        }

        test.assertTrue(RiverPassageDensity.shape(.04, 1, 0, 70, 63) > 0,
            "Open banks outside the continuity channel are preserved");
        test.assertTrue(RiverPassageDensity.shape(.04, 1, .2, 68, 63) < 0,
            "Intermediate cover gradually widens the passage");
        test.assertTrue(RiverPassageDensity.shape(.06, 1, .2, 68, 63) > 0,
            "Intermediate cover does not receive the full tunnel width");
        for (double variation : new double[] { -1, 0, 1 }) {
            for (double mountain : new double[] { 0, .1, .3, .65, 1 }) {
                for (int y = 59; y <= 73; y++) {
                    test.assertTrue(RiverPassageDensity.shape(.01, 1, mountain, variation, y, 63, false) < 0,
                        "Roof and width variation preserve central navigable clearance");
                }

                test.assertTrue(RiverPassageDensity.shape(0, 1, mountain, variation, 81, 63, false) > 0,
                    "Roof variation remains vertically bounded");
            }
        }

        test.assertTrue(RiverPassageDensity.shape(0, 1, 1, -1, 78, 63, false) > 0
                && RiverPassageDensity.shape(0, 1, 1, 1, 78, 63, false) < 0,
            "Broad variation changes the roof height");
        test.assertTrue(RiverPassageDensity.shape(.12, 1, 1, 72, 63) < 0,
            "Covered shoulders retain width above the lower wall");
        for (int y = 56; y <= 63; y++) {
            for (int step = 0; step <= 20; step++) {
                double route = step / 100.0;
                double horizontal = route / .14;
                double vertical = (y - 63) / 8.0;
                double original = horizontal * horizontal + vertical * vertical - 1;
                double actual = RiverPassageDensity.shape(route, 1, 1, y, 63);
                test.assertTrue((actual < 0) == (original < 0),
                    "New shoulders preserve the original underwater cross section");
            }
        }

        var tuning = GenerationSettings.completePreset();
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        TerrainCompilation baseline;
        String previous = System.getProperty("rtg.disableRiverTunnels");
        try {
            System.setProperty("rtg.disableRiverTunnels", "true");
            baseline = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        }
        finally {
            if (previous == null) {
                System.clearProperty("rtg.disableRiverTunnels");
            }
            else {
                System.setProperty("rtg.disableRiverTunnels", previous);
            }
        }

        for (long seed : new long[] { 4229393607241102979L, 1234567L, -7654321L }) {
            var random = RandomState.create(compiled.settings(), compiled.noises(), seed);
            var before = RandomState.create(baseline.settings(), baseline.noises(), seed);
            var routing = RiverRouting.requireSeeded(random.sampler().weirdness(), "Missing river routing");
            var oldRouting = RiverRouting.requireSeeded(before.sampler().weirdness(), "Missing baseline river routing");
            var generator = new NoiseBasedChunkGenerator(
                test.getLevel().getChunkSource().getGenerator().getBiomeSource(),
                Holder.direct(compiled.settings()));
            var oldGenerator = new NoiseBasedChunkGenerator(
                test.getLevel().getChunkSource().getGenerator().getBiomeSource(),
                Holder.direct(baseline.settings()));
            checkOpenBanks(test, random, before, generator, oldGenerator);
            checkApproaches(test, random, generator);
            var placement = new BiomePlacement();
            var sampler = random.sampler();
            var inactiveRouting = new RiverRouting(routing.original(), routing.river(), routing.lake(), routing.marsh(),
                routing.woodlands(), DensityFunctions.constant(1), DensityFunctions.constant(1));
            var unchanged = new Climate.Sampler(sampler.temperature(), sampler.humidity(), sampler.continentalness(),
                sampler.erosion(), sampler.depth(), inactiveRouting, List.of());
            int checked = 0;
            long start = System.nanoTime();
            for (int z = -4096; z <= 4096 && checked < 12; z += 32) {
                for (int x = -4096; x <= 4096 && checked < 12; x += 32) {
                    var context = new DensityFunction.SinglePointContext(x, 70, z);
                    double route = routing.river().compute(context);
                    test.assertTrue(route == oldRouting.river().compute(context), "Cellular route is unchanged");
                    if (route > .01 || TerrainQueryCache.height(random.sampler(), x, z) < 115
                        || random.sampler().continentalness().compute(context) < .04) {
                        continue;
                    }

                    for (int biomeY : new int[] { 60, 64, 68, 72 }) {
                        test.assertTrue(RiverPassageQueries.freshwater(sampler, x, biomeY, z, 63),
                            "Covered passage includes stored biome cells around the water and headroom");
                        test.assertTrue(placement.choose(sampler, x, biomeY, z).family().equals("R"),
                            "Tunnel biome survives mountain and cave selection");
                    }

                    for (int biomeY : new int[] { 0, 52, 84, 128, 320 }) {
                        test.assertTrue(!RiverPassageQueries.freshwater(sampler, x, biomeY, z, 63),
                            "Tunnel ownership remains vertically bounded");
                        test.assertTrue(placement.choose(sampler, x, biomeY, z).biome()
                                .equals(placement.choose(unchanged, x, biomeY, z).biome()),
                            "Unrelated cave and mountain biomes remain unchanged");
                    }

                    test.assertTrue(!RiverPassageQueries.freshwater(unchanged, x, 64, z, 63),
                        "Inactive routing never assigns a tunnel biome");
                    var column = generator.getBaseColumn(x, z, test.getLevel(), random);
                    for (int y = 59; y <= 73; y++) {
                        test.assertTrue(column.getBlock(y).isAir() || !column.getBlock(y).getFluidState().isEmpty(),
                            "Native density retains clearance across the cave branch boundary");
                    }

                    boolean roof = false;
                    for (int y = 87; y < 160; y++) {
                        roof |= !column.getBlock(y).isAir() && column.getBlock(y).getFluidState().isEmpty();
                    }

                    test.assertTrue(roof, "Covered passage retains terrain above its bounded opening");
                    if (checked == 0) {
                        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
                        var source = new RtgBiomeSource(generator.getBiomeSource(), Holder.direct(compiled.settings()),
                            registry);
                        source.bindPlacement(PlacementDefinitions.baseline(), registry, seed);
                        var holder = source.getNoiseBiome(x >> 2, 16, z >> 2, sampler);
                        test.assertTrue(holder.unwrapKey().orElseThrow().identifier().getPath().contains("river"),
                            "Quart biome source resolves tunnel freshwater");
                        source.applyWorldSettings(new WorldLayoutSettings(true, "plains"));
                        test.assertTrue(source.getNoiseBiome(x >> 2, 16, z >> 2, sampler).unwrapKey().orElseThrow()
                            .identifier().getPath().equals("plains"), "Forced authoring biome takes precedence");
                        var excluded = new RtgBiomeSource(generator.getBiomeSource(),
                            Holder.direct(compiled.settings()), registry);
                        excluded.bindPlacement(PlacementDefinitions.baseline()
                            .withExclusions(Set.of("river", "frozen_river"), "plains"), registry, seed);
                        test.assertTrue(excluded.getNoiseBiome(x >> 2, 16, z >> 2, sampler).unwrapKey().orElseThrow()
                            .identifier().getPath().equals("plains"), "Excluded freshwater uses configured fallback");
                        for (int temperature : new int[] { -1, 1 }) {
                            var climate = new Climate.Sampler(DensityFunctions.constant(temperature),
                                sampler.humidity(),
                                sampler.continentalness(), sampler.erosion(), sampler.depth(), routing, List.of());
                            String expected = temperature < 0 ? "frozen_river" : "river";
                            test.assertTrue(placement.choose(climate, x, 64, z).biome().equals(expected),
                                "Tunnel freshwater follows existing cold policy");
                        }

                        var chunk = new ProtoChunk(new ChunkPos(x >> 4, z >> 4), UpgradeData.EMPTY,
                            test.getLevel(), PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
                        var filling = generator.fillFromNoise(Blender.empty(), random,
                            test.getLevel().structureManager(), chunk);
                        test.getLevel().getServer().managedBlock(filling::isDone);
                        filling.join();
                        checkWaterFootprint(test, routing, chunk);
                        for (int y = 59; y <= 73; y++) {
                            var state = chunk.getBlockState(new BlockPos(x, y, z));
                            test.assertTrue(state.is(y < 63 ? Blocks.WATER : Blocks.AIR),
                                "Native chunk aquifer keeps river water and clear headroom beneath the roof");
                        }
                    }

                    if (checked < 3) {
                        System.out.println("RIVER PASSAGE seed=" + seed + " x=" + x + " z=" + z
                            + " height=" + TerrainQueryCache.height(random.sampler(), x, z));
                    }

                    checked++;
                }
            }

            test.assertTrue(checked == 12, "Each seed supplies covered river passages");
            System.out.println(
                "RIVER PASSAGE columns=" + checked + " scanMillis=" + (System.nanoTime() - start) / 1000000);
        }

        test.succeed();
    }

    @GameTest
    public void upperWallVariation(GameTestHelper test) {

        var walls = new RiverPassageDensity(DensityFunctions.constant(.10), DensityFunctions.constant(1),
            DensityFunctions.constant(1), 63).seeded(1234);
        var otherSeed = walls.seeded(-5678);
        var remapped = walls.mapChildren(RiverPassageTest::identity);
        int changedShape = 0;
        int changedSeed = 0;
        for (int z = -64; z <= 64; z += 8) {
            for (int x = -64; x <= 64; x += 8) {
                for (int y = 56; y <= 85; y++) {
                    var point = new DensityFunction.SinglePointContext(x, y, z);
                    double actual = walls.compute(point);
                    double plain = RiverPassageDensity.shape(.10, 1, 1, y, 63);
                    test.assertTrue(actual == remapped.compute(point), "Graph mapping preserves the wall seed");
                    if (y <= 65) {
                        test.assertTrue(actual == plain, "Wall detail leaves the bed and waterline untouched");
                    }

                    if ((actual < 0) != (plain < 0)) {
                        changedShape++;
                    }

                    if ((actual < 0) != (otherSeed.compute(point) < 0)) {
                        changedSeed++;
                    }
                }
            }
        }

        test.assertTrue(changedShape > 0 && changedSeed > 0,
            "3D detail changes the upper boundary and responds to the seed");
        for (double wallsNoise : new double[] { -1, 1 }) {
            for (double mountain : new double[] { 0, .1, .3, .65, 1 }) {
                for (double broad : new double[] { -1, 0, 1 }) {
                    for (int y = 59; y <= 73; y++) {
                        test.assertTrue(
                            RiverPassageDensity.shapedDensity(.01, 1, mountain, broad, y, 63, false, wallsNoise) < 0,
                            "Extreme distortion preserves the central route");
                    }

                    test.assertTrue(
                        RiverPassageDensity.shapedDensity(0, 1, mountain, broad, 81, 63, false, wallsNoise) > 0,
                        "Extreme distortion respects the maximum roof height");
                    test.assertTrue(RiverPassageDensity.shapedDensity(.1, 1, mountain, broad, 62, 63, true, wallsNoise)
                            == RiverPassageDensity.shape(.1, 1, mountain, broad, 62, 63, true),
                        "Water footprint is independent of wall distortion");
                }
            }
        }

        test.succeed();
    }

    private static DensityFunction identity(DensityFunction value) {

        return value;
    }

    private static void checkOpenBanks(GameTestHelper test, RandomState random, RandomState before,
                                       NoiseBasedChunkGenerator generator, NoiseBasedChunkGenerator oldGenerator) {

        var routing = RiverRouting.requireSeeded(random.sampler().weirdness(), "Missing river routing");
        int checked = 0;
        int solidBlocks = 0;
        for (int z = -4096; z <= 4096 && checked < 16; z += 32) {
            for (int x = -4096; x <= 4096 && checked < 16; x += 32) {
                var context = new DensityFunction.SinglePointContext(x, 70, z);
                double route = Math.abs(routing.river().compute(context));
                if (route < .04 || route > .16 || random.sampler().erosion().compute(context) < -.30
                    || random.sampler().continentalness().compute(context) < .04) {
                    continue;
                }

                var column = generator.getBaseColumn(x, z, test.getLevel(), random);
                var original = oldGenerator.getBaseColumn(x, z, test.getLevel(), before);
                for (int y = 55; y <= 87; y++) {
                    if (y >= 63 && !original.getBlock(y).isAir() && original.getBlock(y).getFluidState().isEmpty()) {
                        solidBlocks++;
                    }

                    test.assertTrue(column.getBlock(y).equals(original.getBlock(y)),
                        "Open-bank columns outside the centre match the disabled baseline");
                }

                checked++;
            }
        }

        test.assertTrue(checked == 16, "Each seed supplies open banks for preservation checks");
        test.assertTrue(solidBlocks > 0,
            "Preservation samples include solid banks above water, not just empty river columns");
    }

    private static void checkApproaches(GameTestHelper test, RandomState random, NoiseBasedChunkGenerator generator) {

        var routing = RiverRouting.requireSeeded(random.sampler().weirdness(), "Missing river routing");
        boolean[] checked = new boolean[4];
        int count = 0;
        for (int z = -4096; z <= 4096 && count < checked.length; z += 16) {
            for (int x = -4096; x <= 4096 && count < checked.length; x += 16) {
                var context = new DensityFunction.SinglePointContext(x, 70, z);
                if (Math.abs(routing.river().compute(context)) > .01
                    || random.sampler().continentalness().compute(context) < .04) {
                    continue;
                }

                double mountain = TerrainMasks.mask("mountains", TerrainSignals.sample(random.sampler(), x, z));
                if (mountain < .05 || mountain >= .35) {
                    continue;
                }

                int band = Math.min(3, (int) ((mountain - .05) / .075));
                if (checked[band]) {
                    continue;
                }

                var chunk = new ProtoChunk(new ChunkPos(x >> 4, z >> 4), UpgradeData.EMPTY,
                    test.getLevel(), PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
                var filling = generator.fillFromNoise(Blender.empty(), random, test.getLevel().structureManager(),
                    chunk);
                test.getLevel().getServer().managedBlock(filling::isDone);
                filling.join();
                checkWaterFootprint(test, routing, chunk);
                for (int y = 59; y <= 73; y++) {
                    test.assertTrue(chunk.getBlockState(new BlockPos(x, y, z)).is(y < 63 ? Blocks.WATER : Blocks.AIR),
                        "Native approach retains water and headroom throughout the widening transition");
                }

                checked[band] = true;
                count++;
            }
        }

        test.assertTrue(count == checked.length, "Each seed exercises all four approach bands");
    }


    private static void checkWaterFootprint(GameTestHelper test, RiverRouting routing, ProtoChunk chunk) {

        int samples = 0;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = chunk.getPos().x() * 16 + dx;
                int z = chunk.getPos().z() * 16 + dz;
                if (routing.passageWater().compute(new DensityFunction.SinglePointContext(x, 63, z)) >= 0) {
                    continue;
                }

                for (int y = 56; y < 63; y++) {
                    test.assertTrue(!chunk.getBlockState(new BlockPos(x, y, z)).isAir(),
                        "The shallow river footprint has no native air gaps beneath its waterline");
                    samples++;
                }
            }
        }

        test.assertTrue(samples > 0, "The chunk exercises the passage water footprint");
    }

}
