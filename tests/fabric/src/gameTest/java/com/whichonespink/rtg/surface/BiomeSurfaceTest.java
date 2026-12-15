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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.WorldGenerationContext;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Cover;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Heights;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings.Strata;
import com.whichonespink.rtg.surface.rule.BadlandsStrata;
import com.whichonespink.rtg.surface.rule.BaseSurfaceRules;
import com.whichonespink.rtg.surface.rule.BiomeSurfaceRule;
import com.whichonespink.rtg.terrain.TerrainCompilation;

/**
 * Tests cover and beds through the native surface walk, using controlled hillsides.
 */
public final class BiomeSurfaceTest {

    @GameTest
    public void steppedSnowHeight(GameTestHelper test) {

        for (int step = 0; step < 8; step++) {
            double fraction = (step + 0.5) / 8;
            double solid = 4 * fraction;
            double above = fraction - 1;
            test.assertTrue(SnowSurfacePainter.layers(solid, above, fraction) == step,
                "Compressed air density must preserve snow step " + step);
        }

        test.assertTrue(SnowSurfacePainter.layers(0.5, -0.125, 0.5) == 4, "Half a block needs four layers");
        test.assertTrue(SnowSurfacePainter.layers(0.5, 0, 1) == 7, "Exact upper edge stays below a full block");
        test.assertTrue(SnowSurfacePainter.layers(-1, -2, 0.5) == -1, "No cap over a cut");
        test.assertTrue(SnowSurfacePainter.layers(1, 0.1, 0.5) == -1, "No cap inside solid terrain");
        test.assertTrue(SnowSurfacePainter.layers(Double.NaN, -1, 0.5) == -1, "Reject invalid density");
        for (double fraction : new double[]{-0.1, 0, 1.1, Double.NaN}) {
            test.assertTrue(SnowSurfacePainter.layers(1, -3, fraction) == 2,
                "Keep the density crossing when the terrain height is outside this block");
        }

        test.succeed();
    }

    @GameTest
    public void coverAndStrata(GameTestHelper test) throws Exception {

        var compiled = TerrainCompilation.compile(test.getLevel().registryAccess(), GenerationSettings.completePreset());
        var biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var manager = new BiomeManager(new FixedBiomes(biome), 0);
        var context = new WorldGenerationContext(test.getLevel().getChunkSource().getGenerator(), test.getLevel());
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var base = new SurfaceBook.Base("minecraft:grass_block", "minecraft:dirt", 2);
        var stone = JsonParser.parseString("{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}");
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
                        var rule = new BiomeSurfaceRule(63, new BiomeSurfaceRule.Settings(book.features(), book.base()), normal);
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
