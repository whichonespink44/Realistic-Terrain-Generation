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
    public void terrainSettings(GameTestHelper test) {

        var range = new Preference(Direction.RANGE, 15, 25, 40.0, 55.0, 3);
        var slope = new Condition(10.0, null, false, range);
        var river = new Condition(null, null, false, new Preference(Direction.HIGHER, 0, 1, null, null, 1));
        var settings = new TerrainConditions(Distribution.NOISE_AND_TERRAIN,
            Map.of(Signal.LOCAL_SLOPE, slope, Signal.RIVER_INFLUENCE, river), 0, .5);
        var json = RecipeBook.GSON.toJsonTree(settings);
        test.assertTrue(settings.equals(RecipeBook.GSON.fromJson(json, TerrainConditions.class)),
            "Terrain conditions survive a settings round trip");
        test.assertTrue(settings.needs(Signal.LOCAL_SLOPE) && !settings.needs(Signal.RIVER_INFLUENCE),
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
            test.assertTrue(terrain.sample(Signal.LOCAL_SLOPE, x, 0, 0) == 45, "Local rise/run converts to degrees");
            test.assertTrue(terrain.sample(Signal.BROAD_SLOPE, x, 0, 0) == 0, "Flat regional height field");
            test.assertTrue(terrain.sample(Signal.SHELTER, x, 0, 0) == 0, "Flat land has neutral shelter");
            test.assertTrue(terrain.sample(Signal.RIVER_INFLUENCE, x, 0, 0) == 1, "Routed river wins over weirdness");
        }

        var other = new Climate.Sampler(zero, zero, one, zero, zero, one, List.of());
        var dry = new SurfaceTerrain(chunk, Heightmap.Types.WORLD_SURFACE_WG, other);
        test.assertTrue(dry.riverInfluence(0, 0) == 0 && terrain.riverInfluence(0, 0) == 1,
            "Separate snapshots retain their own sampler and river fallback");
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
                        var columns = new SurfaceColumns(chunk, random.getOrCreateNoise(Noises.SURFACE));
                        var rule = new BiomeSurfaceRule(63, new BiomeSurfaceRule.Settings(book.features(), book.base()),
                            normal);
                        var decoded = BiomeSurfaceRule.CODEC.codec().parse(ops,
                            BiomeSurfaceRule.CODEC.codec().encodeStart(ops, rule).getOrThrow()).getOrThrow();
                        random.surfaceSystem().buildSurface(random, manager, false, context, chunk, null, decoded,
                            Set.of(biome));
                        for (int x = 0; x < 16; x++) {
                            int top = 80 + slope * x;
                            boolean exposed = cover && slope == 1 && inRange;
                            test.assertTrue(columns.exposed(features.cover(), x, 8, 63) == exposed,
                                "Mix gate agrees with the native cover decision at chunk edges and interior");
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
