package com.whichonespink.rtg.surface;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.google.gson.Gson;
import com.google.gson.JsonNull;
import com.mojang.serialization.JsonOps;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import com.whichonespink.rtg.BaselineGenerationTest;
import com.whichonespink.rtg.biome.placement.BiomePlacement;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.biome.SurfaceGeography;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.surface.water.CoastalCliffConnection;
import com.whichonespink.rtg.surface.water.CoastalCliffPalettes;
import com.whichonespink.rtg.surface.water.CoastalCliffStyle;
import com.whichonespink.rtg.surface.water.CoastalCliffSurfaceRule;
import com.whichonespink.rtg.terrain.TerrainCompilation;
import com.whichonespink.rtg.terrain.TerrainSettingsBuilder;

/**
 * Exercises cliff styles through Minecraft's surface walk, including caps, cave gaps and biome exceptions.
 * Style selection is repeatable across chunk boundaries and doesn't alter the terrain router.
 */
public final class CoastalCliffSurfaceTest {

    @GameTest
    public void nativeCliffSurfaces(GameTestHelper test) throws Exception {

        checkNativeSurfaces(test, CoastalCliffPalettes.defaults());
        test.succeed();
    }

    private static void checkNativeSurfaces(GameTestHelper test, CoastalCliffPalettes palettes) throws Exception {

        var resolved = palettes.resolve();
        var tuning = GenerationSettings.completePreset();
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        for (var biomeKey : List.of(Biomes.PLAINS, Biomes.FOREST, Biomes.BADLANDS, Biomes.SNOWY_PLAINS)) {
            var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biomeKey);
            var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
            var zero = DensityFunctions.zero();
            Field seed = Climate.Sampler.class.getDeclaredField("seed");
            seed.setAccessible(true);
            Field field = RandomState.class.getDeclaredField("sampler");
            field.setAccessible(true);
            for (var chunkPos : new ChunkPos[]{new ChunkPos(0, 0), new ChunkPos(-1, 0)}) {
                for (double slope : new double[]{0, 1, 2}) {
                    var depth = new SlopingDepth(slope);
                    var sampler = new Climate.Sampler(zero, zero, zero, DensityFunctions.constant(-.4), depth,
                        DensityFunctions.constant(1), List.of());
                    seed.set(sampler, 4229393607241102979L);
                    field.set(random, sampler);
                    var chunk = fixture(test, chunkPos);
                    var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(),
                        test.getLevel());
                    var manager = new BiomeManager(new FixedBiomes(biome), 0);
                    var rule = new CoastalCliffSurfaceRule(63, -.19, .18, 30, palettes);
                    var previous = CoastalCliffConnection.CURRENT.get();
                    CoastalCliffConnection.CURRENT.set(new CoastalCliffConnection(new OpenCoast(), sampler, 63));
                    try {
                        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule,
                            Set.of(biome));
                    }
                    finally {
                        if (previous == null) {
                            CoastalCliffConnection.CURRENT.remove();
                        }
                        else {
                            CoastalCliffConnection.CURRENT.set(previous);
                        }
                    }

                    for (int dx = 0; dx < 16; dx++) {
                        for (int dz = 0; dz < 16; dz++) {
                            int x = chunkPos.getMinBlockX() + dx;
                            int z = chunkPos.getMinBlockZ() + dz;
                            boolean badlands = biomeKey.equals(Biomes.BADLANDS);
                            boolean frozen = biomeKey.equals(Biomes.SNOWY_PLAINS);
                            double weather = random.getOrCreateNoise(Noises.SURFACE).getValue(x * .22, 71, z * .22);
                            for (int y = 60; y <= 84; y++) {
                                var expected = Blocks.STONE.defaultBlockState();
                                if (y == 70) {
                                    expected = Blocks.AIR.defaultBlockState();
                                }
                                else if (!badlands && slope >= .85 && y > 70 && (slope >= 1.25 || y < 83)) {
                                    double selection = random.getOrCreateNoise(CoastalCliffStyle.NOISE).getValue(x, 0,
                                        z);
                                    var selected = CoastalCliffStyle.family(selection, frozen);
                                    if (!frozen && CoastalCliffStyle.transition(selection)) {
                                        var patches = new CoastalCliffStyle.PatchColumn();
                                        selected = CoastalCliffStyle.family(selection, false,
                                            patches.sample(random.getOrCreateNoise(Noises.SURFACE), x, y, z));
                                    }

                                    expected = CoastalCliffStyle.material(resolved, selected, y, 84, weather);
                                }

                                test.assertTrue(chunk.getBlockState(new BlockPos(x, y, z)).equals(expected),
                                    "Native cliff coverage/cap/cave boundary: " + biomeKey.identifier() + " "
                                        + x + "," + y + "," + z + " slope=" + slope);
                            }
                        }
                    }
                }
            }
        }

    }

    @GameTest
    public void badlandsCoastalBeds(GameTestHelper test) throws Exception {

        var tuning = BaselineGenerationTest.approvedSettings();
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ground = tuning.surface().ground();
        var settings = new BiomeSurfaceRule.Settings(ground.features(), ground.base(), ground.biomes());
        var badlands = new BiomeSurfaceRule(63, settings, SurfaceRules.state(Blocks.STONE.defaultBlockState()));
        var coast = new CoastalCliffSurfaceRule(63, -.19, .18, 30);
        for (var key : List.of(Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS)) {
            var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key);
            test.assertTrue(CoastalCliffStyle.preservesBiome(biome), "Every vanilla badlands variant keeps its strata");
            var manager = new BiomeManager(new FixedBiomes(biome), 0);
            for (var location : new ChunkPos[]{new ChunkPos(0, 0), new ChunkPos(-1, 0)}) {
                var plain = fixture(test, location);
                var coastal = fixture(test, location);
                random.surfaceSystem().buildSurface(random, manager, false, context, plain, null, badlands,
                    Set.of(biome));
                random.surfaceSystem().buildSurface(random, manager, false, context, coastal, null,
                    SurfaceRules.sequence(coast, badlands), Set.of(biome));
                var colours = new HashSet<Block>();
                for (int x = location.getMinBlockX(); x <= location.getMaxBlockX(); x++) {
                    for (int z = location.getMinBlockZ(); z <= location.getMaxBlockZ(); z++) {
                        for (int y = 60; y <= 84; y++) {
                            var pos = new BlockPos(x, y, z);
                            var actual = coastal.getBlockState(pos);
                            test.assertTrue(actual.equals(plain.getBlockState(pos)),
                                "Coastal styles preserve existing badlands blocks at " + pos);
                            if (y < 70) {
                                test.assertTrue(actual.is(Blocks.STONE), "Detached cave floors retain native stone");
                            }
                            else if (y > 70 && y < 80) {
                                var id = BuiltInRegistries.BLOCK.getKey(actual.getBlock());
                                test.assertTrue(id.getPath().endsWith("terracotta"),
                                    "Lower coastal faces retain terracotta beds");
                                colours.add(actual.getBlock());
                            }
                        }
                    }
                }

                test.assertTrue(colours.size() >= 3, "Coastal faces retain several existing strata colours");
            }
        }

        test.succeed();
    }

    @GameTest
    public void paletteTransitionBands(GameTestHelper test) {

        for (double weather : new double[]{-2, -.5, 0, .5, 2}) {
            for (double selection : new double[]{-.5, -.171, -.129, 0, .129, .171, .5}) {
                test.assertTrue(CoastalCliffStyle.family(selection, false, weather)
                    == CoastalCliffStyle.family(selection, false), "Outside transition bands the palette is unchanged");
                test.assertTrue(CoastalCliffStyle.family(selection, true, weather) == CoastalCliffStyle.Family.FROZEN,
                    "Frozen palettes bypass transitions");
            }
        }

        test.assertTrue(CoastalCliffStyle.family(-.15, false, -.5) == CoastalCliffStyle.Family.DARK
                && CoastalCliffStyle.family(-.15, false, .5) == CoastalCliffStyle.Family.WARM,
            "Dark/warm boundary contains both palettes");
        test.assertTrue(CoastalCliffStyle.family(.15, false, -.5) == CoastalCliffStyle.Family.WARM
                && CoastalCliffStyle.family(.15, false, .5) == CoastalCliffStyle.Family.PALE,
            "Warm/pale boundary contains both palettes");
        test.succeed();
    }

    @GameTest
    public void patchContinuityAndScreenshotSites(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var noise = random.getOrCreateNoise(Noises.SURFACE);
        var styles = random.getOrCreateNoise(CoastalCliffStyle.NOISE);
        int[][] sites = {{3030, -4643}, {2786, -5461}, {-1, -16}, {16, 0}};
        for (int[] site : sites) {
            var patches = new CoastalCliffStyle.PatchColumn();
            int varied = 0;
            for (int z = site[1] - 8; z <= site[1] + 8; z++) {
                for (int x = site[0] - 8; x <= site[0] + 8; x++) {
                    double selection = styles.getValue(x, 0, z);
                    var families = new HashSet<CoastalCliffStyle.Family>();
                    for (int y = 92; y >= 60; y--) {
                        double value = patches.sample(noise, x, y, z);
                        var fresh = new CoastalCliffStyle.PatchColumn();
                        test.assertTrue(value == fresh.sample(noise, x, y, z),
                            "Patch anchors are independent of traversal history and chunk boundaries");
                        int cell = Math.floorDiv(y, 4);
                        double lower = noise.getValue(x * 4.0, cell * 16.0, z * 4.0);
                        double upper = noise.getValue(x * 4.0, (cell + 1) * 16.0, z * 4.0);
                        double f = Math.floorMod(y, 4) / 4.0;
                        test.assertTrue(value == lower + (upper - lower) * f * f * (3 - 2 * f)
                                || Math.abs(value - (lower + (upper - lower) * f * f * (3 - 2 * f))) < 1e-12,
                            "Cached patch equals independent anchor interpolation");
                        families.add(CoastalCliffStyle.family(selection, false, value));
                    }

                    if (families.size() > 1) {
                        varied++;
                    }
                }
            }

            if (site[0] > 2000) {
                test.assertTrue(varied > 20, "Both screenshot areas contain vertically broken palette patches");
            }

            System.out.println("CLIFF PATCH site=" + site[0] + "," + site[1] + " variedColumns=" + varied);
        }

        test.succeed();
    }

    @GameTest
    public void frozenLayers(GameTestHelper test) {

        var palettes = CoastalCliffPalettes.defaults();
        test.assertTrue(palettes.frozen().layers().equals(List.of(
                new CoastalCliffPalettes.Layer("minecraft:packed_ice", 1),
                new CoastalCliffPalettes.Layer("minecraft:packed_ice", 5),
                new CoastalCliffPalettes.Layer("minecraft:packed_ice", 12))),
            "Frozen keeps three editable accepted layers");
        var authored = new CoastalCliffPalettes.Palette(List.of(
            new CoastalCliffPalettes.Layer("minecraft:gold_block", 1)));
        var materials = palettes.with(CoastalCliffStyle.Family.FROZEN, authored).resolve();
        for (double weather : new double[]{-2, -.2, 0, .25, .35, .6, 2}) {
            for (int y = -32; y <= 100; y++) {
                for (int top : new int[]{y, y + 1, y + 24}) {
                    test.assertTrue(CoastalCliffStyle.material(materials, CoastalCliffStyle.Family.FROZEN,
                            y, top, weather).is(Blocks.GOLD_BLOCK),
                        "Frozen authored beds have no fixed snow or ice overrides");
                    var expected = Blocks.PACKED_ICE;
                    test.assertTrue(CoastalCliffStyle.material(CoastalCliffStyle.Family.FROZEN,
                        y, top, weather).is(expected), "Frozen layers align by world height rather than column top");
                }
            }
        }

        test.succeed();
    }

    @GameTest
    public void authoredPalettes(GameTestHelper test) throws Exception {

        var defaults = CoastalCliffPalettes.defaults();
        var custom = defaults;
        var beds = new CoastalCliffPalettes.Palette(List.of(
            new CoastalCliffPalettes.Layer("minecraft:gold_block", 2),
            new CoastalCliffPalettes.Layer("minecraft:diamond_block", 3)));
        for (var family : CoastalCliffStyle.Family.values()) {
            custom = custom.with(family, beds);
        }

        var original = GenerationSettings.completePreset();
        var tuning = original.withCoast(original.coast().withPalettes(custom));
        var json = new Gson();
        test.assertTrue(json.fromJson(json.toJson(tuning), GenerationSettings.class).equals(tuning),
            "Edited palettes survive authoring save/load");
        var old = json.toJsonTree(tuning).getAsJsonObject();
        old.getAsJsonObject("coast").remove("palettes");
        test.assertTrue(json.fromJson(old, GenerationSettings.class).equals(original),
            "Older settings acquire exact default palettes without changing other settings");
        var ruleJson = CoastalCliffSurfaceRule.prepend(JsonNull.INSTANCE, 63, tuning.coast())
            .getAsJsonObject().getAsJsonArray("sequence").get(0);
        var decoded = CoastalCliffSurfaceRule.CODEC.codec().parse(JsonOps.INSTANCE, ruleJson).getOrThrow();
        test.assertTrue(decoded.palettes().equals(custom), "Compiled surface rule receives authored palettes");
        test.assertTrue(tuning.coast().withCliffs(new GenerationSettings.CliffHeights(15, 30))
                .withOceanFloor(22).withShelfHeight(48).withOceanAt(-.2).withLandAt(.2).palettes().equals(custom),
            "Coastal terrain edits retain palettes");
        var materials = custom.resolve();
        for (int y = -20; y <= 100; y++) {
            var expected = Blocks.DIAMOND_BLOCK.defaultBlockState();
            if (Math.floorMod(y, 5) < 2) {
                expected = Blocks.GOLD_BLOCK.defaultBlockState();
            }

            test.assertTrue(CoastalCliffStyle.material(materials, CoastalCliffStyle.Family.WARM, y, 100, 0)
                .equals(expected), "Custom thicknesses define the exact repeating beds");
        }

        var missing = defaults.with(CoastalCliffStyle.Family.PALE, new CoastalCliffPalettes.Palette(List.of(
            new CoastalCliffPalettes.Layer("missing_mod:rock", 1))));
        test.assertTrue(CoastalCliffStyle.material(missing.resolve(), CoastalCliffStyle.Family.PALE, 80, 90, 0)
            .is(Blocks.STONE), "Absent modded blocks fall back without losing their saved IDs");
        for (int thickness : new int[]{0, 33}) {
            boolean rejected = false;
            try {
                new CoastalCliffPalettes.Layer("minecraft:stone", thickness);
            }
            catch (IllegalArgumentException expected) {
                rejected = true;
            }

            test.assertTrue(rejected, "Layer bounds reject empty or excessive thicknesses");
        }

        checkNativeSurfaces(test, custom);
        test.succeed();
    }

    private static ProtoChunk fixture(GameTestHelper test, ChunkPos position) {

        var chunk = new ProtoChunk(position, UpgradeData.EMPTY, test.getLevel(),
            PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
        var block = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 60; y <= 84; y++) {
                    if (y != 70) {
                        chunk.setBlockState(block.set(position.getMinBlockX() + x, y, position.getMinBlockZ() + z),
                            Blocks.STONE.defaultBlockState());
                    }
                }
            }
        }

        Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    @GameTest
    public void styleFieldAndComparison(GameTestHelper test) throws Exception {

        test.assertTrue(CoastalCliffStyle.material(CoastalCliffStyle.Family.PALE, 83, 90, 0).is(Blocks.CALCITE)
                && CoastalCliffStyle.material(CoastalCliffStyle.Family.PALE, 84, 90, 0).is(Blocks.DIORITE)
                && BuiltInRegistries.BLOCK.getKey(CoastalCliffStyle.material(
                CoastalCliffStyle.Family.PALE, 85, 90, 0).getBlock()).toString().equals("minecraft:white_concrete_powder"),
            "Pale beds retain authored calcite, diorite and white concrete powder ordering");
        test.assertTrue(CoastalCliffStyle.material(CoastalCliffStyle.Family.DARK, 72, 84, 0).is(Blocks.TUFF),
            "Dark family includes distinct sedimentary beds");
        test.assertTrue(CoastalCliffStyle.material(CoastalCliffStyle.Family.FROZEN, 80, 84, .6).is(Blocks.PACKED_ICE),
            "Frozen layers include stable packed ice");
        test.assertTrue(CoastalCliffStyle.material(CoastalCliffStyle.Family.FROZEN, 73, 84, 0).is(Blocks.PACKED_ICE),
            "Frozen seams retain the accepted packed-ice material");
        int dripstone = 0, packedMud = 0, brown = 0;
        for (int y = 72; y < 90; y++) {
            var material = CoastalCliffStyle.material(CoastalCliffStyle.Family.WARM, y, 90, 0);
            if (material.is(Blocks.DRIPSTONE_BLOCK)) {
                dripstone++;
            }
            else if (material.is(Blocks.PACKED_MUD)) {
                packedMud++;
            }
            else if (BuiltInRegistries.BLOCK.getKey(material.getBlock()).toString().equals(
                "minecraft:brown_concrete_powder")) {
                brown++;
            }
        }

        test.assertTrue(dripstone == 12 && packedMud == 5 && brown == 1,
            "Warm cliffs have a dripstone body, broad packed-mud beds and restrained dark seams");
        for (double selection : new double[]{-1, -.15, 0, .15, 1}) {
            test.assertTrue(CoastalCliffStyle.family(selection, true) == CoastalCliffStyle.Family.FROZEN,
                "Adding warm cliffs doesn't change frozen selection");
        }

        test.assertTrue(CoastalCliffStyle.family(-.15, false) == CoastalCliffStyle.Family.DARK
                && CoastalCliffStyle.family(0, false) == CoastalCliffStyle.Family.WARM
                && CoastalCliffStyle.family(.15, false) == CoastalCliffStyle.Family.PALE,
            "Three style regions have deterministic boundaries");
        var styled = GenerationSettings.completePreset();
        var cliffs = styled.coast().cliffs();
        var biome = styled.withCoast(styled.coast().withCliffs(new GenerationSettings.CliffHeights(
            cliffs.minimum(), cliffs.maximum(), GenerationSettings.CliffSurface.BIOME)));
        var styledJson = TerrainSettingsBuilder.build(styled);
        var biomeJson = TerrainSettingsBuilder.build(biome);
        test.assertTrue(styledJson.get("noise_router").equals(biomeJson.get("noise_router")),
            "Switching cliff surfaces preserves the entire terrain router");
        test.assertTrue(!biomeJson.get("surface_rule").toString().contains("rtg:coastal_cliff_surface"),
            "Biome comparison bypasses the coastal rule and its sampling");
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), styled);
        var first = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var repeat = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var other = RandomState.create(compiled.settings(), compiled.noises(), 1234567L);
        var noise = first.getOrCreateNoise(CoastalCliffStyle.NOISE);
        var sameNoise = repeat.getOrCreateNoise(CoastalCliffStyle.NOISE);
        var otherNoise = other.getOrCreateNoise(CoastalCliffStyle.NOISE);
        int pale = 0, dark = 0, warm = 0, different = 0, adjacentChanges = 0, samples = 0;
        for (int x = -8192; x <= 8192; x += 32) {
            for (int z = -8192; z <= 8192; z += 256) {
                double value = noise.getValue(x, 0, z);
                test.assertTrue(value == sameNoise.getValue(x, 0, z), "Style field repeats for the same seed");
                var family = CoastalCliffStyle.family(value, false);
                if (family == CoastalCliffStyle.Family.PALE) {
                    pale++;
                }
                else if (family == CoastalCliffStyle.Family.DARK) {
                    dark++;
                }
                else {
                    warm++;
                }

                if (family != CoastalCliffStyle.family(otherNoise.getValue(x, 0, z), false)) {
                    different++;
                }

                if (family != CoastalCliffStyle.family(noise.getValue(x + 1, 0, z), false)) {
                    adjacentChanges++;
                }

                samples++;
            }
        }

        test.assertTrue(pale > samples / 10 && dark > samples / 10 && warm > samples / 10 && different > samples / 5,
            "All three styles occupy broad seeded regions");
        test.assertTrue(adjacentChanges < samples / 100, "Style selection doesn't flicker between adjacent columns");
        double checksum = 0;
        for (int pass = 0; pass < 3; pass++) {
            long start = System.nanoTime();
            for (int i = 0; i < 200000; i++) {
                checksum += noise.getValue(i & 4095, 0, i >> 12);
            }

            System.out.println("CLIFF STYLE sampling pass=" + pass + " samples=200000 elapsedMs="
                + (System.nanoTime() - start) / 1000000.0);
        }

        test.assertTrue(Double.isFinite(checksum), "Finite style samples");
        System.out.println(
            "CLIFF STYLE regions pale=" + pale + " dark=" + dark + " warm=" + warm + " changedSeed=" + different
                + " adjacentChanges=" + adjacentChanges + "/" + samples);
        test.succeed();
    }

    @GameTest
    public void connectedCoastalCoverage(GameTestHelper test) throws Exception {

        GenerationSettings tuning;
        try (var input = CoastalCliffSurfaceTest.class.getResourceAsStream("/coastal-surface-terrain.json")) {
            if (input == null) {
                throw new IllegalStateException("Missing coastal surface terrain fixture");
            }

            tuning = new Gson().fromJson(new InputStreamReader(input, StandardCharsets.UTF_8),
                GenerationSettings.class);
        }
        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), tuning);
        int[][] locations = {{1202, -2690}, {738, -1752}, {-5230, -10528}, {7086, -10112},
            {-5350, -9632}, {-5344, -3110}, {-11808, -7708}, {-10898, -9664}};
        int[][] inland = {{1, 0}, {0, -1}, {-1, 0}, {1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, 0}};
        for (int index = 0; index < locations.length; index++) {
            long seed = index == 0 ? -1105126637L : 4229393607241102979L;
            var random = RandomState.create(compiled.settings(), compiled.noises(), seed);
            var sampler = random.sampler();
            var geography = new RealCoast();
            var generator = new NoiseBasedChunkGenerator(
                test.getLevel().getChunkSource().getGenerator().getBiomeSource(),
                Holder.direct(compiled.settings()));
            var key = Biomes.PLAINS;
            if (index >= 2 && index <= 4) {
                key = Biomes.SNOWY_PLAINS;
            }
            else if (index >= 5) {
                key = Biomes.BADLANDS;
            }

            var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(key);
            var manager = new BiomeManager(new FixedBiomes(biome), 0);
            var context = new WorldGenerationContext(generator, test.getLevel());
            var rule = new CoastalCliffSurfaceRule(63, -.19, .18, tuning.coast().cliffs().maximum());
            int before = 0, after = 0;
            long nanos = 0;
            var origin = new ChunkPos(locations[index][0] >> 4, locations[index][1] >> 4);
            for (int offset = 0; offset < 2; offset++) {
                var pos = new ChunkPos(origin.x() + offset * inland[index][0], origin.z() + offset * inland[index][1]);
                var baseline = new ProtoChunk(pos, UpgradeData.EMPTY, test.getLevel(),
                    PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
                var filtered = new ProtoChunk(pos, UpgradeData.EMPTY, test.getLevel(),
                    PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
                for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                    for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
                        int top = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, test.getLevel(),
                            random) - 1;
                        for (int y = 59; y <= top; y++) {
                            var block = new BlockPos(x, y, z);
                            baseline.setBlockState(block, Blocks.STONE.defaultBlockState());
                            filtered.setBlockState(block, Blocks.STONE.defaultBlockState());
                        }
                    }
                }

                Heightmap.primeHeightmaps(baseline, Set.of(Heightmap.Types.OCEAN_FLOOR_WG));
                Heightmap.primeHeightmaps(filtered, Set.of(Heightmap.Types.OCEAN_FLOOR_WG));
                var previous = CoastalCliffConnection.CURRENT.get();
                try {
                    CoastalCliffConnection.CURRENT.set(new CoastalCliffConnection(new OpenCoast(), sampler, 63));
                    random.surfaceSystem().buildSurface(random, manager, false, context, baseline, null, rule,
                        Set.of(biome));
                    var connection = new CoastalCliffConnection(geography, sampler, 63);
                    CoastalCliffConnection.CURRENT.set(connection);
                    long start = System.nanoTime();
                    random.surfaceSystem().buildSurface(random, manager, false, context, filtered, null, rule,
                        Set.of(biome));
                    nanos += System.nanoTime() - start;
                    var fresh = new CoastalCliffConnection(geography, sampler, 63);
                    for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                        for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
                            test.assertTrue(connection.connected(x, z) == fresh.connected(x, z),
                                "Connection is independent of surface cache population at " + x + "," + z);
                            for (int y = 63; y <= 95; y++) {
                                var block = new BlockPos(x, y, z);
                                var original = baseline.getBlockState(block);
                                var actual = filtered.getBlockState(block);
                                boolean painted = !original.isAir() && !original.is(Blocks.STONE);
                                boolean retained = !actual.isAir() && !actual.is(Blocks.STONE);
                                if (painted) {
                                    before++;
                                }

                                if (retained) {
                                    after++;
                                    test.assertTrue(actual.equals(original),
                                        "Accepted paint retains its exact palette");
                                }
                            }
                        }
                    }
                }
                finally {
                    if (previous == null) {
                        CoastalCliffConnection.CURRENT.remove();
                    }
                    else {
                        CoastalCliffConnection.CURRENT.set(previous);
                    }
                }
            }

            System.out.println("COAST COVERAGE fixture=" + index + " before=" + before + " after=" + after
                + " surfaceMs=" + nanos / 1000000.0);
            if (index == 0) {
                test.assertTrue(before > 0 && after == 0, "Reported inland paint is removed");
            }
            else if (index < 5) {
                test.assertTrue(before > 0 && after == before, "Accepted ordinary/frozen face coverage retained");
            }
            else {
                test.assertTrue(before == 0 && after == 0, "Badlands bypass remains unchanged");
            }
        }

        test.succeed();
    }

    private static final class RealCoast implements SurfaceGeography {

        private final BiomePlacement placement = new BiomePlacement();

        @Override
        public String naturalSurfaceBiome(int x, int z, Climate.Sampler sampler) {

            throw new AssertionError("Cliff connection must not query final biomes");
        }

        @Override
        public boolean forcedSurfaceBiome() {

            return false;
        }

        @Override
        public double coastalSurfaceHeight(int x, int z, Climate.Sampler sampler) {

            return placement.surfaceHeight(sampler, x, z);
        }

        @Override
        public boolean connectedShore(int x, int z, Climate.Sampler sampler) {

            return placement.connectedShore(sampler, x, z);
        }
    }

    private static final class OpenCoast implements SurfaceGeography {

        @Override
        public String naturalSurfaceBiome(int x, int z, Climate.Sampler sampler) {

            return "minecraft:stony_shore";
        }

        @Override
        public boolean forcedSurfaceBiome() {

            return false;
        }

        @Override
        public double coastalSurfaceHeight(int x, int z, Climate.Sampler sampler) {

            return 63;
        }

        @Override
        public boolean connectedShore(int x, int z, Climate.Sampler sampler) {

            return true;
        }
    }

    private record FixedBiomes(Holder<Biome> biome) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return biome;
        }
    }

    private static final class SlopingDepth implements DensityFunction.SimpleFunction {

        private final double slope;

        private SlopingDepth(double slope) {

            this.slope = slope;
        }

        @Override
        public double compute(FunctionContext context) {

            return (84 + context.blockX() * slope - 128) / 128;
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

            throw new UnsupportedOperationException("Fixture only");
        }
    }
}
