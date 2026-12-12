package com.whichonespink.rtg.surface;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Cover;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Heights;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Strata;
import com.whichonespink.rtg.surface.TerrainConditions.Condition;
import com.whichonespink.rtg.surface.TerrainConditions.Direction;
import com.whichonespink.rtg.surface.TerrainConditions.Distribution;
import com.whichonespink.rtg.surface.TerrainConditions.Preference;
import com.whichonespink.rtg.surface.TerrainConditions.Signal;
import com.whichonespink.rtg.surface.rule.BadlandsStrata;
import com.whichonespink.rtg.surface.rule.BaseSurfaceRules;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Tests cover and beds through the native surface walk, using controlled hillsides.
 */
public final class BiomeSurfaceTest {

    @GameTest
    public void terrainMixes(GameTestHelper test) {

        var zero = DensityFunctions.constant(0);
        var sampler = new Climate.Sampler(zero, zero, zero, zero, zero, zero, List.of());
        var terrain = new SurfaceTerrain(fixture(test, 1), Heightmap.Types.OCEAN_FLOOR_WG, sampler);
        var higher = new Preference(Direction.HIGHER, 17, 27, null, null, 3);
        var lower = new Preference(Direction.LOWER, 45, 0, null, null, 1);
        var band = new Preference(Direction.RANGE, 10, 20, 30.0, 40.0, 1);
        test.assertTrue(band.score(10) == 0 && band.score(15) == .5 && band.score(20) == 1
            && band.score(30) == 1 && band.score(35) == .5 && band.score(40) == 0, "Range ramps and plateau");

        var limits = new Condition(17.0, 27.0, true, higher);
        var gradient = new Condition(45.0, 45.0, false, lower);
        var rules = Map.of(Signal.ELEVATION, limits, Signal.LOCAL_SLOPE, gradient);
        var settings = new TerrainConditions(Distribution.TERRAIN, rules, .5, .75);
        var original = SurfaceBook.Rule.forest();
        var rule = original.terrain(settings);
        test.assertTrue(settings.suitability(terrain, 5, 8, 63) == .375, "Weighted preferences combine");
        test.assertTrue(!SurfaceRuntime.accepts(rule, terrain, 1, 9, 8, 63)
            && SurfaceRuntime.accepts(rule, terrain, 1, 10, 8, 63)
            && !SurfaceRuntime.accepts(rule, terrain, 1, 11, 8, 63), "Inclusive suitability and hard limits");

        var disabled = new Preference(Direction.HIGHER, 0, 1, null, null, 0);
        var onlyLimits = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.ELEVATION, new Condition(85.0, null, false, disabled)), .5, 1);
        test.assertTrue(!SurfaceRuntime.accepts(rule.terrain(onlyLimits), terrain, 2, 4, 0, 63)
                && SurfaceRuntime.accepts(rule.terrain(onlyLimits), terrain, 2, 5, 0, 63),
            "Zero weight preserves restrictions without requiring a score");

        var legacy = RecipeBook.GSON.toJsonTree(original).getAsJsonObject();
        test.assertTrue(!legacy.has("terrain") && RecipeBook.GSON.fromJson(legacy, SurfaceBook.Rule.class)
            .conditions().equals(TerrainConditions.noise()), "Existing rules keep their noise-only format");
        var edited = rule.with(2, .25).block("minecraft:stone").ground(List.of("minecraft:dirt"))
            .enabled(false).selection(SurfaceBook.Selection.ABOVE);
        var duplicate = edited.duplicate();
        var book = new SurfaceBook(Map.of("minecraft:forest", List.of(original, edited, duplicate)));
        var encoded = SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        test.assertTrue(SurfaceBook.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow().equals(book)
            && settings.equals(edited.conditions()) && !edited.id().equals(duplicate.id())
            && settings.equals(duplicate.conditions()), "Round trips, sliders and duplication retain terrain inputs");

        var combined = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, Map.of(Signal.ELEVATION, limits), 0, .5);
        for (var selection : SurfaceBook.Selection.values()) {
            var noise = original.selection(selection);
            var mix = noise.terrain(combined);
            for (int x = 0; x < 16; x++) {
                boolean expected = x <= 10 && SurfaceRuntime.matches(noise, SurfaceRuntime.noise(2, noise, x, 0));
                test.assertTrue(SurfaceRuntime.accepts(mix, terrain, 2, x, 0, 63) == expected,
                    "Zero influence keeps the exact patch inside the limits");
            }
        }

        var favourHigh = Map.of(Signal.ELEVATION, new Condition(null, null, true, higher));
        var moderate = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, favourHigh, .5, .5);
        var strong = new TerrainConditions(Distribution.NOISE_AND_TERRAIN, favourHigh, 1, .5);
        for (var selection : SurfaceBook.Selection.values()) {
            var noise = original.selection(selection);
            var middle = noise.terrain(moderate);
            var maximum = noise.terrain(strong);
            int changes = 0;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    boolean a = SurfaceRuntime.accepts(noise, terrain, 2, x, z, 63);
                    boolean b = SurfaceRuntime.accepts(middle, terrain, 2, x, z, 63);
                    boolean c = SurfaceRuntime.accepts(maximum, terrain, 2, x, z, 63);
                    if (x < 5) {
                        test.assertTrue((!c || b) && (!b || a), "Low ground can only lose coverage");
                    }
                    else if (x > 5) {
                        test.assertTrue((!a || b) && (!b || c), "High ground can only gain coverage");
                    }
                    else {
                        test.assertTrue(a == b && b == c, "Neutral ground retains the patch");
                    }

                    if (a != c) {
                        changes++;
                    }
                }
            }

            test.assertTrue(changes > 0, "Influence shifts patch boundaries for " + selection);
        }

        test.succeed();
    }

    @GameTest
    public void terrainSettings(GameTestHelper test) {

        var range = new Preference(Direction.RANGE, 15, 25, 40.0, 55.0, 3);
        var slope = new Condition(10.0, null, false, range);
        var river = new Condition(null, null, false, new Preference(Direction.HIGHER, 0, 1, null, null, 1));
        var settings = new TerrainConditions(Distribution.NOISE_AND_TERRAIN,
            Map.of(Signal.LOCAL_SLOPE, slope, Signal.RIVER_INFLUENCE, river, Signal.VALLEY_INFLUENCE, river,
                Signal.LAKE_INFLUENCE, river),
            0, .5);
        var json = RecipeBook.GSON.toJsonTree(settings);
        test.assertTrue(settings.equals(RecipeBook.GSON.fromJson(json, TerrainConditions.class)),
            "Terrain conditions survive a settings round trip");
        test.assertTrue(settings.needs(Signal.LOCAL_SLOPE) && !settings.needs(Signal.RIVER_INFLUENCE)
                && !settings.needs(Signal.VALLEY_INFLUENCE) && !settings.needs(Signal.LAKE_INFLUENCE),
            "At zero influence only hard limits require samples");
        var terrain = new TerrainConditions(Distribution.TERRAIN, settings.conditions(), 0, .5);
        test.assertTrue(terrain.needs(Signal.RIVER_INFLUENCE), "Terrain-only scoring ignores noise influence");
        for (var signal : Signal.values()) {
            test.assertTrue(!TerrainConditions.noise().needs(signal), "Noise alone requires no terrain samples");
        }

        boolean rejected = false;
        try {
            new TerrainConditions(Distribution.TERRAIN, Map.of(Signal.RIVER_INFLUENCE, slope), .5, .5);
        }
        catch (IllegalArgumentException expected) {
            rejected = true;
        }

        test.assertTrue(rejected, "River influence rejects slope units");
        test.succeed();
    }

    @GameTest
    public void terrainSnapshot(GameTestHelper test) {

        var chunk = fixture(test, 1);
        var zero = DensityFunctions.constant(0);
        var one = DensityFunctions.constant(1);
        var routing = new RiverRouting(one, zero, one);
        var sampler = new Climate.Sampler(zero, zero, one, zero, zero, routing, List.of());
        var terrain = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG, sampler);
        for (int x : new int[]{0, 7, 15}) {
            test.assertTrue(terrain.sample(Signal.ELEVATION, x, 0, 63) == 17 + x, "Sea-relative ground height");
            test.assertTrue(terrain.sample(Signal.LOCAL_SLOPE, x, 0, 0) == 0, "Flat field at the boundary");
            test.assertTrue(terrain.sample(Signal.BROAD_SLOPE, x, 0, 0) == 0, "Flat regional height field");
            test.assertTrue(terrain.sample(Signal.SHELTER, x, 0, 0) == 0, "Flat land has neutral shelter");
            test.assertTrue(terrain.sample(Signal.RIVER_INFLUENCE, x, 0, 0) == 1, "Routed river wins over weirdness");
        }

        var other = new Climate.Sampler(zero, zero, one, zero, zero, one, List.of());
        // The fixture rises by one block per X while the sampled field is flat.
        for (int distance = 0; distance <= 3; distance++) {
            double expected = distance * 15.0;
            for (int z : new int[]{distance, 15 - distance}) {
                double angle = terrain.sample(Signal.LOCAL_SLOPE, 8, z, 0);
                test.assertTrue(Math.abs(angle - expected) < 1e-9, "Slope blend at distance " + distance);
                test.assertTrue(terrain.local().top(8, z) == 88, "The slope blend preserves actual ground height");
            }
        }

        var dry = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG, other);
        test.assertTrue(dry.riverInfluence(0, 0) == 0 && terrain.riverInfluence(0, 0) == 1,
            "Separate snapshots retain their own sampler and river fallback");

        var fringe = new RiverRouting(one, DensityFunctions.constant(.2), one);
        var bank = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, zero, zero, fringe, List.of()));
        test.assertTrue(bank.sample(Signal.VALLEY_INFLUENCE, 0, 0, 0) > .5 && bank.riverInfluence(0, 0) == 0,
            "Valley influence extends beyond the river channel");
        var channelLimit = new Condition(null, .1, false, null);
        var valley = new Condition(null, null, false, new Preference(Direction.HIGHER, .1, .9, null, null, 1));
        var settings = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.RIVER_INFLUENCE, channelLimit, Signal.VALLEY_INFLUENCE, valley), 1, .5);
        var rule = SurfaceBook.Rule.forest().terrain(settings);
        test.assertTrue(SurfaceRuntime.accepts(rule, bank, 1, 0, 0, 63)
                && !SurfaceRuntime.accepts(rule, terrain, 1, 0, 0, 63)
                && !SurfaceRuntime.accepts(rule, dry, 1, 0, 0, 63),
            "A valley preference and river restriction can select the banks independently");
        test.succeed();
    }

    @GameTest
    public void lakeInfluence(GameTestHelper test) {

        var chunk = fixture(test, 0);
        var zero = DensityFunctions.constant(0);
        var one = DensityFunctions.constant(1);
        var lake = new RiverRouting(one, one, one);
        var river = new RiverRouting(one, zero, zero);
        var basin = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, lake, List.of()));
        var channel = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, river, List.of()));
        var fallback = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG,
            new Climate.Sampler(zero, zero, one, one, zero, zero, List.of()));
        var preference = new Preference(Direction.HIGHER, .1, .9, null, null, 1);
        var settings = new TerrainConditions(Distribution.TERRAIN,
            Map.of(Signal.LAKE_INFLUENCE, new Condition(null, null, false, preference)), 1, .5);
        var rule = SurfaceBook.Rule.forest().terrain(settings);
        test.assertTrue(basin.valleyInfluence(0, 0) == 0 && basin.riverInfluence(0, 0) == 0
            && SurfaceRuntime.accepts(rule, basin, 1, 0, 0, 63), "Lakes can match outside river valleys");
        test.assertTrue(!SurfaceRuntime.accepts(rule, channel, 1, 0, 0, 63) && channel.riverInfluence(0, 0) == 1,
            "A river alone does not trigger lake influence");
        test.assertTrue(fallback.lakeInfluence(0, 0) == 0, "Without lake routing the lake signal is zero");
        test.succeed();
    }

    @GameTest
    public void coverAndStrata(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(),
            GenerationSettings.completePreset());
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var base = new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 2);
        var stone = JsonParser.parseString(
            "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}");
        var normalJson = BaseSurfaceRules.apply(stone, Map.of("minecraft:plains", base), 63).getAsJsonObject();
        var sequence = normalJson.getAsJsonArray("sequence");
        // The fixture provides finished terrain rather than a NoiseChunk preliminary-height cache.
        sequence.set(0, sequence.get(0).getAsJsonObject().get("then_run"));
        var normal = SurfaceRules.RuleSource.CODEC.parse(ops, normalJson).getOrThrow();
        for (boolean cover : new boolean[]{false, true}) {
            for (boolean strata : new boolean[]{false, true}) {
                for (int slope : new int[]{0, 1}) {
                    for (boolean inRange : new boolean[]{false, true}) {
                        var heights = new Heights(true, 0, 4096);
                        if (!inRange) {
                            heights = new Heights(false, 120, 130);
                        }

                        var features = new BiomeSurfaceSettings(new Cover(cover, .5, 0, heights),
                            new Strata(strata, List.of(new BadlandsStrata.Layer("minecraft:gold_block", 2),
                                new BadlandsStrata.Layer("minecraft:diamond_block", 3)), 0, 4, heights));
                        var book = new SurfaceBook(Map.of(), null, Map.of("minecraft:plains", base))
                            .features("minecraft:plains", features);
                        var roundTrip = SurfaceBook.CODEC.parse(JsonOps.INSTANCE,
                            SurfaceBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow()).getOrThrow();
                        test.assertTrue(roundTrip.equals(book), "Surface book round trip keeps independent settings");
                        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
                        var chunk = fixture(test, slope);
                        var columns = new SurfaceColumns(chunk, random.getOrCreateNoise(Noises.SURFACE),
                            random.sampler());
                        var rule = new BiomeSurfaceRule(63, new BiomeSurfaceRule.Settings(book.features(), book.base()),
                            normal);
                        var decoded = BiomeSurfaceRule.CODEC.codec().parse(ops,
                            BiomeSurfaceRule.CODEC.codec().encodeStart(ops, rule).getOrThrow()).getOrThrow();
                        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, decoded,
                            Set.of(biome));
                        for (int x = 0; x < 16; x++) {
                            int top = 80 + slope * x;
                            boolean exposed = columns.exposed(features.cover(), x, 8, 63);
                            if (x >= 3 && x <= 12) {
                                test.assertTrue(exposed == (cover && slope == 1 && inRange),
                                    "Interior slope follows the generated blocks");
                            }

                            for (int y = top - 5; y <= top; y++) {
                                var expected = Blocks.STONE;
                                if (strata && inRange && (exposed || y < top - 2)) {
                                    expected = Math.floorMod(y, 5) < 2 ? Blocks.GOLD_BLOCK : Blocks.DIAMOND_BLOCK;
                                }
                                else if (!exposed && y == top) {
                                    expected = Blocks.GRASS_BLOCK;
                                }
                                else if (!exposed && y >= top - 2) {
                                    expected = Blocks.DIRT;
                                }

                                var actual = chunk.getBlockState(new BlockPos(x, y, 8));
                                test.assertTrue(actual.is(expected), "Native surface: cover=" + cover + " strata="
                                    + strata + " slope=" + slope + " inRange=" + inRange + " y=" + y
                                    + " expected=" + expected + " actual=" + actual);
                            }
                        }
                    }
                }
            }
        }

        var cave = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.LUSH_CAVES);
        var layered = new BiomeManager(new LayeredBiomes(biome, cave), 0);
        var random = RandomState.create(compiled.settings(), compiled.noises(), 4229393607241102979L);
        var stoneRule = SurfaceRules.RuleSource.CODEC.parse(ops, stone).getOrThrow();
        checkBiomeChanges(test, random, context, layered, stoneRule, biome, cave);

        var cover = new Cover(true, .5, 0, new Heights(true, 2, 4));
        test.assertTrue(!cover.exposed(1, 0, 64, 63) && cover.exposed(1, 0, 65, 63)
                && cover.exposed(1, 0, 67, 63) && !cover.exposed(1, 0, 68, 63),
            "Sea-relative bounds are inclusive and independent of absolute height");
        var old = RecipeBook.GSON.toJsonTree(new SurfaceBook(Map.of())).getAsJsonObject();
        old.remove("features");
        test.assertTrue(RecipeBook.GSON.fromJson(old, SurfaceBook.class).features().isEmpty(),
            "Older books opt no biome into the new system");
        test.succeed();
    }

    private static void checkBiomeChanges(GameTestHelper test, RandomState random, WorldGenerationContext context,
                                          BiomeManager manager, SurfaceRules.RuleSource normal, Holder<Biome> plains,
                                          Holder<Biome> cave) {

        var chunk = fixture(test, 0);
        var strata = new Strata(true, List.of(new BadlandsStrata.Layer("minecraft:gold_block", 1)),
            0, 4, new Heights(false, 60, 80));
        var settings = new BiomeSurfaceRule.Settings(Map.of("minecraft:plains", new BiomeSurfaceSettings(null, strata)),
            Map.of("minecraft:plains", new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 0)));
        var rule = new BiomeSurfaceRule(63, settings, normal);
        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, rule, Set.of(plains, cave));

        // Cross the cave and return to the same biome without changing X or Z.
        for (int y = 79; y >= 60; y--) {
            var position = new BlockPos(8, y, 8);
            var expected = manager.getBiome(position).is(Biomes.PLAINS) ? Blocks.GOLD_BLOCK : Blocks.STONE;
            test.assertTrue(chunk.getBlockState(position).is(expected), "Strata track biome changes at Y " + y);
        }
    }

    private record LayeredBiomes(Holder<Biome> plains, Holder<Biome> cave) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return y >= 17 && y < 19 ? cave : plains;
        }
    }

    private static ProtoChunk fixture(GameTestHelper test, int slope) {

        var chunk = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, test.getLevel(),
            PalettedContainerFactory.create(test.getLevel().registryAccess()), null);
        var position = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 60; y <= 80 + slope * x; y++) {
                    chunk.setBlockState(position.set(x, y, z), Blocks.STONE.defaultBlockState());
                }
            }
        }

        Heightmap.primeHeightmaps(chunk, Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
        return chunk;
    }

    private record FixedBiomes(Holder<Biome> biome) implements BiomeManager.NoiseBiomeSource {

        @Override
        public Holder<Biome> getNoiseBiome(int x, int y, int z) {

            return biome;
        }
    }
}
