package com.whichonespink.rtg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkPyramid;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.pinklib.io.JsonDocumentFile;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.DecorationEngine;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.UnderwaterBrushes;
import com.whichonespink.rtg.decoration.brush.helper.PlacementSupport;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.carpet.Carpets;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTreeSettings;
import com.whichonespink.rtg.decoration.feature.fallentree.FallenTrees;
import com.whichonespink.rtg.decoration.feature.ore.OreDeposits;
import com.whichonespink.rtg.decoration.feature.tree.TreePlacement;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;
import com.whichonespink.rtg.decoration.feature.tree.species.betula.TreeBetulaPendulaSnag;
import com.whichonespink.rtg.decoration.feature.tree.species.pinus.TreePinusPonderosaSnag;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.WorldSettingsTest;
import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldSettingsSnapshot;
import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.SurfaceRuntime;
import com.whichonespink.rtg.surface.TerrainConditions;
import com.whichonespink.rtg.surface.TerrestrialSurface;
import com.whichonespink.rtg.surface.water.OceanFloorMaterials;
import com.whichonespink.rtg.surface.water.OceanSurfaceRule;
import com.whichonespink.rtg.terrain.sampling.TerrainSampler;

/**
 * Checks surface painting, recipe dispatch, settings persistence and generation repeatability in GameTest.
 *
 * <p>Uses controlled platforms and pools to check actual placed blocks, including preserved water and resource
 * ores. Fresh-generator comparisons check query-order independence rather than authored biome distributions.
 */
public final class SmokeGameTest {

    @GameTest
    public void brokenBirchSnags(GameTestHelper test) {

        Set<Map<BlockPos, BlockState>> shapes = new HashSet<>();
        for (int height : new int[]{7, 9, 16, 48}) {
            for (long seed = 0; seed < 16; seed++) {
                var first = snagPlan(height, seed);
                test.assertTrue(first.equals(snagPlan(height, seed)), "Snag geometry must be repeatable");
                shapes.add(first);
                Set<BlockPos> visited = new HashSet<>();
                ArrayDeque<BlockPos> pending = new ArrayDeque<>();
                pending.add(BlockPos.ZERO);
                while (!pending.isEmpty()) {
                    BlockPos position = pending.removeFirst();
                    if (!first.containsKey(position) || !visited.add(position)) {
                        continue;
                    }

                    for (Direction direction : Direction.values()) {
                        pending.add(position.relative(direction));
                    }
                }

                test.assertTrue(visited.size() == first.size(), "Snag timber must remain face-connected");
                int fullHeightColumns = 0;
                for (int x = 0; x < 2; x++) {
                    for (int z = 0; z < 2; z++) {
                        if (first.containsKey(new BlockPos(x, height - 1, z))) {
                            fullHeightColumns++;
                        }
                    }
                }

                test.assertTrue(fullHeightColumns == 1, "Broken top must be uneven");
                for (var entry : first.entrySet()) {
                    test.assertTrue(entry.getValue().is(Blocks.BIRCH_LOG), "Snags must contain only timber");
                    test.assertTrue(entry.getKey().getY() < height, "Snag exceeded its height");
                }
            }
        }

        test.assertTrue(shapes.size() > 32, "Different seeds should vary the broken silhouette");
        var world = test.getLevel();
        BlockPos origin = platform(test, 205).above();
        var region = region(world, origin);
        var variant = TreeBrushSettings.Variant.defaults(TreeType.BETULA_PENDULA_SNAG)
            .materials("minecraft:diamond_block", null);
        BlockPos obstruction = origin.above(5);
        world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), 18);
        var blocked = TreeType.BETULA_PENDULA_SNAG.generateBrush(region, origin, variant, 12, new Random(10));
        test.assertTrue(!blocked.success() && world.getBlockState(origin).isAir(),
            "Blocked snag must fail without leaving a partial trunk");
        world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), 18);
        var placed = TreeType.BETULA_PENDULA_SNAG.generateBrush(region, origin, variant, 12, new Random(10));
        test.assertTrue(placed.success() && world.getBlockState(origin).is(Blocks.DIAMOND_BLOCK),
            "Snag brush must honour custom wood materials");
        test.succeed();
    }

    private static Map<BlockPos, BlockState> snagPlan(int height, long seed) {

        var tree = new TreeBetulaPendulaSnag();
        tree.setLogBlock(Blocks.BIRCH_LOG.defaultBlockState());
        tree.setBranchBlock(Blocks.BIRCH_LOG.defaultBlockState());
        tree.setLeavesBlock(Blocks.BIRCH_LEAVES.defaultBlockState());
        tree.setTrunkSize(4);
        tree.setCrownSize(height - 4);
        var canvas = TreeCanvas.plan(BlockPos.ZERO, 8);
        if (!tree.generate(canvas, new Random(seed), BlockPos.ZERO)) {
            throw new AssertionError("Snag planning failed");
        }

        return canvas.plannedBlocks();
    }

    @GameTest
    public void brokenPineSnags(GameTestHelper test) {

        Set<Map<BlockPos, BlockState>> shapes = new HashSet<>();
        for (int height : new int[]{7, 9, 16, 48}) {
            for (long seed = 0; seed < 16; seed++) {
                var first = pineSnagPlan(height, seed);
                test.assertTrue(first.equals(pineSnagPlan(height, seed)), "Snag geometry must be repeatable");
                shapes.add(first);
                Set<BlockPos> visited = new HashSet<>();
                ArrayDeque<BlockPos> pending = new ArrayDeque<>();
                pending.add(BlockPos.ZERO);
                while (!pending.isEmpty()) {
                    BlockPos position = pending.removeFirst();
                    if (!first.containsKey(position) || !visited.add(position)) {
                        continue;
                    }

                    for (Direction direction : Direction.values()) {
                        pending.add(position.relative(direction));
                    }
                }

                test.assertTrue(visited.size() == first.size(), "Snag timber must remain face-connected");
                int fullHeightColumns = 0;
                for (int x = 0; x < 2; x++) {
                    for (int z = 0; z < 2; z++) {
                        if (first.containsKey(new BlockPos(x, height - 1, z))) {
                            fullHeightColumns++;
                        }
                    }
                }

                test.assertTrue(fullHeightColumns == 1, "Broken top must be uneven");
                for (var entry : first.entrySet()) {
                    test.assertTrue(entry.getValue().is(Blocks.SPRUCE_LOG), "Snags must contain only timber");
                    test.assertTrue(entry.getKey().getY() < height, "Snag exceeded its height");
                }
            }
        }

        test.assertTrue(shapes.size() > 32, "Different seeds should vary the broken silhouette");
        var world = test.getLevel();
        BlockPos origin = platform(test, 205).above();
        var region = region(world, origin);
        var variant = TreeBrushSettings.Variant.defaults(TreeType.PINUS_PONDEROSA_SNAG)
            .materials("minecraft:diamond_block", null);
        BlockPos obstruction = origin.above(5);
        world.setBlock(obstruction, Blocks.STONE.defaultBlockState(), 18);
        var blocked = TreeType.PINUS_PONDEROSA_SNAG.generateBrush(region, origin, variant, 12, new Random(10));
        test.assertTrue(!blocked.success() && world.getBlockState(origin).isAir(),
            "Blocked snag must fail without leaving a partial trunk");
        world.setBlock(obstruction, Blocks.AIR.defaultBlockState(), 18);
        var placed = TreeType.PINUS_PONDEROSA_SNAG.generateBrush(region, origin, variant, 12, new Random(10));
        test.assertTrue(placed.success() && world.getBlockState(origin).is(Blocks.DIAMOND_BLOCK),
            "Snag brush must honour custom wood materials");
        test.succeed();
    }

    private static Map<BlockPos, BlockState> pineSnagPlan(int height, long seed) {

        var tree = new TreePinusPonderosaSnag();
        tree.setLogBlock(Blocks.SPRUCE_LOG.defaultBlockState());
        tree.setBranchBlock(Blocks.SPRUCE_LOG.defaultBlockState());
        tree.setLeavesBlock(Blocks.SPRUCE_LEAVES.defaultBlockState());
        tree.setTrunkSize(4);
        tree.setCrownSize(height - 4);
        var canvas = TreeCanvas.plan(BlockPos.ZERO, 8);
        if (!tree.generate(canvas, new Random(seed), BlockPos.ZERO)) {
            throw new AssertionError("Snag planning failed");
        }

        return canvas.plannedBlocks();
    }

    @GameTest
    public void surfacePainting(GameTestHelper test) throws Exception {

        var palette = OceanFloorMaterials.Palette.defaults().resolve();
        for (String family : List.of("warm", "lukewarm", "temperate", "cold")) {
            for (double sediment : new double[]{-1, -.18, .25, .42, .67, 1}) {
                for (double detail : new double[]{-.5, .5}) {
                    var material = palette[OceanSurfaceRule.select(family, sediment, detail)][0];
                    test.assertTrue(material.is(Blocks.SAND) || material.is(Blocks.GRAVEL) || material.is(Blocks.CLAY),
                        "Ocean palettes retain sediment across the former exposed-rock threshold: " + family);
                }
            }
        }

        var world = test.getLevel();
        var position = platform(test, 230);
        var region = region(world, position);
        var deepWater = new BlockPos(position.getX(), -63, position.getZ());
        for (int depth = 0; depth < 128; depth++) {
            world.setBlock(deepWater.above(depth), Blocks.WATER.defaultBlockState(), 18);
        }

        world.setBlock(deepWater.above(128), Blocks.AIR.defaultBlockState(), 18);
        test.assertTrue(PlacementSupport.waterDepth(region, deepWater) == 128,
            "Aquatic depth counts a full column above a Y-64 seabed");
        world.setBlock(deepWater.above(128), Blocks.WATER.defaultBlockState(), 18);
        test.assertTrue(PlacementSupport.waterDepth(region, deepWater) == 129,
            "Aquatic depth distinguishes columns exceeding the configured maximum");

        var rule = SurfaceBook.Rule.forest().block("minecraft:podzol").with(2, 0).with(3,
            1).selection(SurfaceBook.Selection.BELOW);
        var entries = Map.of("minecraft:forest", List.of(rule));
        var extend = new TerrestrialSurface(TerrestrialSurface.Mode.EXTEND, null, null, false);
        var features = Map.of("minecraft:forest", BiomeSurfaceSettings.defaults().treatment(extend));
        var groundChunk = world.getChunk(position);
        var ground = surfaceBoundary(world, position, groundChunk);
        SurfaceRuntime.paintExtensions(ground, groundChunk, new SurfaceBook(entries), null);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                test.assertTrue(world.getBlockState(position.offset(x, 0, z)).is(Blocks.GRASS_BLOCK),
                    "Stored mixes stay inactive until a mode is selected");
            }
        }

        SurfaceRuntime.paintExtensions(ground, groundChunk,
            new SurfaceBook(entries, null, Map.of(), Map.of(), features), null);
        int painted = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                if (world.getBlockState(position.offset(x, 0, z)).is(Blocks.PODZOL)) {
                    painted++;
                }
            }
        }

        test.assertTrue(painted > 0, "Ground uses Forest at the painted block even when the air above is River");

        var limit = new TerrainConditions.Condition(230.0, 230.0, false, null);
        var terrain = new TerrainConditions(TerrainConditions.Distribution.TERRAIN,
            Map.of(TerrainConditions.Signal.ELEVATION, limit), .5, .5);
        var match = rule.terrain(terrain).ground(List.of("minecraft:podzol")).block("minecraft:moss_block");
        var reject = match.terrain(terrain.with(TerrainConditions.Signal.ELEVATION,
            new TerrainConditions.Condition(231.0, null, false, null))).block("minecraft:stone");
        entries = Map.of("minecraft:forest", List.of(reject, match, match.block("minecraft:gravel")));
        SurfaceRuntime.paintExtensions(ground, groundChunk,
            new SurfaceBook(entries, null, Map.of(), Map.of(), features), null);
        int moss = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                if (world.getBlockState(position.offset(x, 0, z)).is(Blocks.MOSS_BLOCK)) {
                    moss++;
                }
            }
        }

        test.assertTrue(moss == painted, "First matching terrain rule replaces eligible ground");

        // Exercise the actual native surface builder on a controlled submerged stone shelf.
        var ops = net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE,
            world.registryAccess());
        var vanilla = world.registryAccess().lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(
            NoiseGeneratorSettings.OVERWORLD).value();
        var json = NoiseGeneratorSettings.DIRECT_CODEC.encodeStart(ops, vanilla).getOrThrow().getAsJsonObject();
        json.addProperty("sea_level", 248);
        json.add("surface_rule",
            OceanSurfaceRule.apply(com.google.gson.JsonParser.parseString(
                "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:stone\"}}"), 248));
        var settings = NoiseGeneratorSettings.DIRECT_CODEC.parse(ops, json).getOrThrow();
        var warm = world.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.WARM_OCEAN);
        var generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(warm), Holder.direct(settings));
        var random = RandomState.create(settings, world.registryAccess().lookupOrThrow(Registries.NOISE), 1234L);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = -2; y <= 0; y++) {
                    world.setBlock(position.offset(x, y, z), Blocks.STONE.defaultBlockState(), 18);
                }

                for (int y = 1; y <= 17; y++) {
                    world.setBlock(position.offset(x, y, z), Blocks.WATER.defaultBlockState(), 18);
                }
            }
        }

        world.setBlock(position.offset(6, 0, 6), Blocks.IRON_ORE.defaultBlockState(), 18);
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                world.getChunk((position.getX() >> 4) + cx, (position.getZ() >> 4) + cz).fillBiomesFromNoise((x, y, z,
                                                                                                              sampler) -> warm,
                    random.sampler());
            }
        }

        Heightmap.primeHeightmaps(world.getChunkAt(position), Set.of(Heightmap.Types.OCEAN_FLOOR_WG,
            Heightmap.Types.WORLD_SURFACE_WG));
        // Blending expects a generation-stage chunk. Keep writes visible on the test shelf.
        var surfaceChunk = new ImposterProtoChunk(world.getChunkAt(position), true);
        var surfaceRegion = region(world, position, surfaceChunk);
        generator.buildSurface(surfaceRegion, world.structureManager(), random, surfaceChunk);
        var shelf = world.getBlockState(position.offset(4, 0, 4));
        test.assertTrue(shelf.is(Blocks.SAND) || shelf.is(Blocks.SANDSTONE),
            "Native ocean rules paint the shelf: " + shelf);
        test.assertTrue(world.getBlockState(position.offset(4, -1, 4)).is(Blocks.SANDSTONE),
            "Native ocean rules support sand");
        test.assertTrue(world.getBlockState(position.offset(4, 1, 4)).is(Blocks.WATER),
            "Native ocean rules preserve water");
        test.assertTrue(world.getBlockState(position.offset(6, 0, 6)).is(Blocks.IRON_ORE),
            "Native surface building preserves non-base blocks");
        var frame = new ChunkDecorationContext(RecipeBook.empty(), region, position);
        ChunkDecorationContext.CURRENT.set(frame);
        try {
            frame.feature = "minecraft:ore_dirt";
            test.assertTrue(!OreDeposits.allowed(new BlockPos(position.getX() + 4, 45, position.getZ() + 4)),
                "Ocean deposit defaults apply below Y60 without an authored recipe");
            frame.feature = "minecraft:ore_iron_middle";
            test.assertTrue(OreDeposits.allowed(new BlockPos(position.getX() + 4, 45, position.getZ() + 4)),
                "Ocean deposit limits preserve resource ores");
            for (var biome : List.of(Biomes.RIVER, Biomes.FROZEN_RIVER)) {
                var river = world.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome);
                for (int cx = -1; cx <= 1; cx++) {
                    for (int cz = -1; cz <= 1; cz++) {
                        world.getChunk((position.getX() >> 4) + cx,
                            (position.getZ() >> 4) + cz).fillBiomesFromNoise((x, y, z, c) -> river, random.sampler());
                    }
                }

                for (String feature : OreDeposits.defaults(biome.identifier().toString()).keySet()) {
                    frame.feature = feature;
                    test.assertTrue(!OreDeposits.allowed(new BlockPos(position.getX() + 4, 45, position.getZ() + 4)),
                        "River deposit defaults protect submerged beds: " + biome + " / " + feature);
                }

                frame.feature = "minecraft:ore_iron_middle";
                test.assertTrue(OreDeposits.allowed(new BlockPos(position.getX() + 4, 45, position.getZ() + 4)),
                    "River deposit limits preserve resource ores");
            }
        }
        finally {
            ChunkDecorationContext.CURRENT.remove();
        }

        test.succeed();
    }

    @GameTest
    public void treesOnSelectedIce(GameTestHelper test) {

        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            int fixture = 190;
            for (TreeType tree : List.of(TreeType.PINUS_PONDEROSA, TreeType.PICEA_PUNGENS)) {
                var world = test.getLevel();
                var position = platform(test, fixture++);
                for (int x = -16; x < 32; x++) {
                    for (int z = -16; z < 32; z++) {
                        for (int y = -2; y <= 0; y++) {
                            world.setBlock(position.offset(x, y, z), Blocks.PACKED_ICE.defaultBlockState(), 18);
                        }
                    }
                }

                var region = region(world, position);
                var anchor = position.offset(8, 1, 8);
                String biome = region.getBiome(anchor).unwrapKey().orElseThrow().identifier().toString();
                var variant = TreeBrushSettings.Variant.defaults(tree).palette("rtg:ice_tree");
                var brush = TreePlacement.create().withSettings(new TreeBrushSettings(3, List.of(variant)));
                var frame = new ChunkDecorationContext(RecipeBook.empty(), region, position);
                frame.brush = brush;
                ChunkDecorationContext.CURRENT.set(frame);
                test.assertTrue(!tree.acceptsGround(Blocks.PACKED_ICE.defaultBlockState()),
                    "Ordinary trees still reject unselected packed ice");
                test.assertTrue(!TreePlacement.place(region, anchor, biome, brush, new Random(1234)),
                    "Unselected ice floor cannot generate trees");
                var filter = PlacementFilter.defaults().ground(List.of("minecraft:packed_ice"));
                brush = brush.filters(filter);
                frame.brush = brush;
                test.assertTrue(tree.acceptsGround(Blocks.PACKED_ICE.defaultBlockState()),
                    "Explicit ground selection reaches the generator");
                var obstacle = anchor.offset(1, 0, 0);
                world.setBlock(obstacle, Blocks.BLUE_ICE.defaultBlockState(), 18);
                test.assertTrue(!TreePlacement.place(region, anchor, biome, brush, new Random(1234)),
                    "Above-ground ice still blocks nearby placement");
                world.setBlock(obstacle, Blocks.AIR.defaultBlockState(), 18);
                boolean placed = false;
                for (int attempt = 0; attempt < 8 && !placed; attempt++) {
                    placed = TreePlacement.place(region, anchor, biome, brush, new Random(1234 + attempt));
                }

                test.assertTrue(placed, "Normal ice-palette tree generates on selected packed ice: " + tree);
                test.assertTrue(world.getBlockState(anchor).is(Blocks.PACKED_ICE),
                    "Tree trunk is actually committed above the ice floor");
            }
        }
        finally {
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        test.succeed();
    }

    @GameTest
    public void fallenTreeMaterials(GameTestHelper test) {

        int fixture = 195;
        for (var material : List.of(Blocks.MAGMA_BLOCK, Blocks.STRIPPED_BIRCH_LOG, Blocks.STRIPPED_BIRCH_WOOD)) {
            var world = test.getLevel();
            var position = platform(test, fixture++);
            var region = region(world, position);
            var anchor = position.offset(8, 1, 8);
            String biome = region.getBiome(anchor).unwrapKey().orElseThrow().identifier().toString();
            String id = BuiltInRegistries.BLOCK.getKey(material).toString();
            var brush = FallenTrees.create().withSettings(new FallenTreeSettings(3, 3,
                List.of(new WeightedBlock(id, 100))));
            test.assertTrue(FallenTrees.place(region, anchor, biome, brush, new Random(1234)),
                "Fallen tree supports selected material " + id);
            int placed = 0;
            for (int x = -3; x <= 3; x++) {
                for (int z = -3; z <= 3; z++) {
                    var state = world.getBlockState(anchor.offset(x, 0, z));
                    if (state.is(material)) {
                        placed++;
                        if (state.hasProperty(RotatedPillarBlock.AXIS)) {
                            test.assertTrue(state.getValue(RotatedPillarBlock.AXIS).isHorizontal(),
                                "Fallen timber retains horizontal orientation");
                        }
                    }
                }
            }

            test.assertTrue(placed == 3, "Entire selected-material trunk was placed");
        }

        test.assertTrue(!FallenTrees.acceptsMaterial(Blocks.AIR.defaultBlockState())
                && !FallenTrees.acceptsMaterial(Blocks.WATER.defaultBlockState())
                && !FallenTrees.acceptsMaterial(Blocks.CHEST.defaultBlockState()),
            "Unsafe static-decoration materials remain excluded");
        test.succeed();
    }

    @GameTest
    public void carpetSupports(GameTestHelper test) {

        var world = test.getLevel();
        var position = platform(test, 170).offset(8, 0, 8);
        var region = region(world, position);
        String biome = world.getBiome(position).unwrapKey().orElseThrow().identifier().toString();
        var brush = Carpets.create().withSettings(new PatchSettings(0, 1, 1, 1, 0, false,
            List.of(new WeightedBlock("minecraft:moss_carpet", 100))));
        for (var plant : List.of(Blocks.WILDFLOWERS, Blocks.PINK_PETALS, Blocks.POPPY, Blocks.SHORT_GRASS)) {
            world.setBlock(position.above(), plant.defaultBlockState(), 18);
            world.setBlock(position.above(2), Blocks.AIR.defaultBlockState(), 18);
            boolean placed = Carpets.place(region, position.above(), biome, brush, new Random(1));
            test.assertTrue(!placed, "Carpets must reject plant supports: " + plant);
            test.assertTrue(world.getBlockState(position.above()).is(plant)
                && world.getBlockState(position.above(2)).isAir(), "Existing plants remain uncovered");
        }

        for (var support : List.of(Blocks.GRASS_BLOCK, Blocks.MOSSY_COBBLESTONE)) {
            world.setBlock(position, support.defaultBlockState(), 18);
            world.setBlock(position.above(), Blocks.AIR.defaultBlockState(), 18);
            test.assertTrue(Carpets.place(region, position.above(), biome, brush, new Random(1)),
                "Carpets still accept solid ground and rocks");
            test.assertTrue(world.getBlockState(position.above()).is(Blocks.MOSS_CARPET),
                "Moss rests directly on its solid support");
        }

        for (var type : SlabType.values()) {
            world.setBlock(position, Blocks.MOSSY_COBBLESTONE_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE, type), 18);
            world.setBlock(position.above(), Blocks.AIR.defaultBlockState(), 18);
            boolean expected = type != SlabType.BOTTOM;
            boolean placed = Carpets.place(region, position.above(), biome, brush, new Random(1));
            test.assertTrue(placed == expected, "Carpet support follows the slab top face: " + type);
            test.assertTrue(world.getBlockState(position.above()).is(Blocks.MOSS_CARPET) == expected,
                "Moss must not float above a lower slab");
        }

        test.succeed();
    }

    @GameTest
    public void decorations(GameTestHelper test) {

        var world = test.getLevel();
        var position = platform(test, 180);
        var region = region(world, position);
        var tree = TreePlacement.create().withSettings(new TreeBrushSettings(4,
            List.of(TreeBrushSettings.Variant.defaults(TreeType.QUERCUS_FALCATA).minHeight(8).maxHeight(8))));
        var cover = PatchBrushes.create("rtg:carpets");
        var recipe = BiomeRecipe.empty().brushes(List.of(tree.distribution(new BrushDistribution(16, 32,
            0)), cover.distribution(new BrushDistribution(32, 32, 0))));
        var entries = new HashMap<String, BiomeRecipe>();
        world.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(
            b -> entries.put(b.key().identifier().toString(), recipe));
        var frame = new ChunkDecorationContext(new RecipeBook(4, entries), region, position);
        ChunkDecorationContext.CURRENT.set(frame);
        try {
            DecorationEngine.decorate(frame);
        }
        finally {
            ChunkDecorationContext.CURRENT.remove();
        }

        int logs = 0, carpets = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 1; y < 25; y++) {
                    var state = world.getBlockState(position.offset(x, y, z));
                    if (state.is(net.minecraft.tags.BlockTags.LOGS)) {
                        logs++;
                    }

                    if (state.is(Blocks.MOSS_CARPET)) {
                        carpets++;
                    }
                }
            }
        }

        test.assertTrue(logs > 0 && carpets > 0, "Recipe dispatch places both trees and ground cover");

        // The same recipe pipeline must support wet decoration without draining its water.
        var allKinds = new HashSet<String>();

        // Each brush needs an unobstructed bed; earlier brushes must not consume its test sites.
        for (String type : UnderwaterBrushes.TYPES.keySet()) {
            var wet = platform(test, 210);
            var wetRegion = region(world, wet);
            for (int x = -16; x < 32; x++) {
                for (int z = -16; z < 32; z++) {
                    world.setBlock(wet.offset(x, 0, z), Blocks.GRAVEL.defaultBlockState(), 18);
                    for (int y = 1; y <= 5; y++) {
                        world.setBlock(wet.offset(x, y, z),
                            (x >= 12 ? Blocks.DIRT : Blocks.WATER).defaultBlockState(), 18);
                    }
                }
            }

            for (int cx = -1; cx <= 1; cx++) {
                for (int cz = -1; cz <= 1; cz++) {
                    Heightmap.primeHeightmaps(world.getChunk((wet.getX() >> 4) + cx, (wet.getZ() >> 4) + cz),
                        Set.of(Heightmap.Types.OCEAN_FLOOR_WG, Heightmap.Types.WORLD_SURFACE_WG));
                }
            }

            var template = UnderwaterBrushes.create(type);
            var brush = new Brush(type, template.name(), type, true,
                new BrushDistribution(32, 32, 0), template.settings());
            var wetEntries = new HashMap<String, BiomeRecipe>();
            world.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(
                b -> wetEntries.put(b.key().identifier().toString(), BiomeRecipe.empty().brushes(List.of(brush))));
            var wetFrame = new ChunkDecorationContext(new RecipeBook(4, wetEntries), wetRegion, wet);
            ChunkDecorationContext.CURRENT.set(wetFrame);
            try {
                DecorationEngine.decorate(wetFrame);
            }
            finally {
                ChunkDecorationContext.CURRENT.remove();
            }

            int water = 0;
            var kinds = new HashSet<String>();
            for (int x = -6; x < 22; x++) {
                for (int z = -6; z < 22; z++) {
                    for (int y = 1; y <= 5; y++) {
                        var state = world.getBlockState(wet.offset(x, y, z));
                        if (state.is(Blocks.WATER)) {
                            water++;
                        }

                        if (state.getBlock() instanceof net.minecraft.world.level.block.SlabBlock) {
                            kinds.add("stone");
                            if (state.getValue(
                                net.minecraft.world.level.block.SlabBlock.TYPE) != net.minecraft.world.level.block.state.properties.SlabType.DOUBLE) {
                                test.assertTrue(state.getFluidState().isSource(),
                                    "Submerged half slabs retain source water");
                            }
                        }

                        if (state.is(net.minecraft.tags.BlockTags.LOGS)) {
                            kinds.add("wood");
                        }

                        if (state.is(Blocks.MANGROVE_ROOTS)) {
                            kinds.add("roots");
                        }

                        if (state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS)) {
                            kinds.add("vegetation");
                        }

                        if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().endsWith("coral_fan")) {
                            kinds.add("debris");
                            test.assertTrue(state.getFluidState().isSource(), "Underwater debris retains source water");
                        }

                        test.assertTrue(!state.isAir(), "Wet decoration does not create air pockets");
                    }
                }
            }

            test.assertTrue(!kinds.isEmpty(), "Underwater brush places its material: " + type);
            allKinds.addAll(kinds);
            test.assertTrue(water > 100, "Underwater brush preserves pool water: " + type);
        }

        test.assertTrue(allKinds.size() == 5,
            "Underwater recipe dispatch produces supported objects and vegetation: " + allKinds);
        test.succeed();
    }

    @GameTest
    public void settingsPersistence(GameTestHelper test) throws Exception {

        WorldSettingsTest.run(test);
        DecorationSettingsTest.verify(test);
        var folder = Files.createTempDirectory(Path.of("."), "smoke-settings-");
        var value = GenerationSettings.completePreset().withElevation(.1);
        var file = new JsonDocumentFile<GenerationSettings>(GenerationSettings.class, 8 * 1024 * 1024);
        file.write(folder.resolve("rtg-workbench/terrain.json"), value);
        test.assertTrue(WorldSettingsSnapshot.applied(folder).equals(value),
            "World settings survive disk save and fresh load");
        test.succeed();
    }

    @GameTest
    public void generationRepeatability(GameTestHelper test) throws Exception {

        var reg = test.getLevel().registryAccess();
        var biomes = MultiNoiseBiomeSource.createFromPreset(
            reg.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST).getOrThrow(
                MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var settings = reg.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(
            net.minecraft.resources.ResourceKey.create(Registries.NOISE_SETTINGS,
                Rtg.id("baseline_v1/terrain"))).value();
        var a = new TerrainSampler(reg, biomes, 1234567L, settings);
        var b = new TerrainSampler(reg, biomes, 1234567L, settings);
        var values = new ArrayList<String>();
        for (int i = 0; i < 12; i++) {
            int x = i * 47 - 256, z = i * 31 - 192;
            values.add(a.height(x, z) + ":" + a.biome(x, 200, z));
        }

        for (int i = 11; i >= 0; i--) {
            int x = i * 47 - 256, z = i * 31 - 192;
            test.assertTrue(values.get(i).equals(b.height(x, z) + ":" + b.biome(x, 200, z)),
                "Fresh generators agree regardless of query order");
        }

        test.succeed();
    }

    private static BlockPos platform(GameTestHelper test, int y) {

        var world = test.getLevel();
        var o = test.absolutePos(BlockPos.ZERO);
        var p = new BlockPos((o.getX() >> 4) * 16 + y * 16, y, (o.getZ() >> 4) * 16);
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                world.getChunk((p.getX() >> 4) + cx, (p.getZ() >> 4) + cz);
            }
        }

        for (int x = -16; x < 32; x++) {
            for (int z = -16; z < 32; z++) {
                for (int dy = -2; dy < 32; dy++) {
                    var position = p.offset(x, dy, z);
                    if (dy < 0) {
                        world.setBlock(position, Blocks.DIRT.defaultBlockState(), 18);
                    }
                    else if (dy == 0) {
                        world.setBlock(position, Blocks.GRASS_BLOCK.defaultBlockState(), 18);
                    }
                    else {
                        world.setBlock(position, Blocks.AIR.defaultBlockState(), 18);
                    }
                }
            }
        }

        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                Heightmap.primeHeightmaps(world.getChunk((p.getX() >> 4) + cx, (p.getZ() >> 4) + cz),
                    Set.of(Heightmap.Types.WORLD_SURFACE_WG));
            }
        }

        return p;
    }

    private static WorldGenRegion region(ServerLevel world, BlockPos position) {

        return region(world, position, world.getChunkAt(position));
    }

    private static WorldGenRegion region(ServerLevel world, BlockPos position, ChunkAccess centre) {

        var step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.FEATURES);
        return new WorldGenRegion(world, cache(world, position, centre), step, centre);
    }

    private static WorldGenRegion surfaceBoundary(ServerLevel world, BlockPos position, ChunkAccess centre) {

        var step = ChunkPyramid.GENERATION_PYRAMID.getStepTo(ChunkStatus.SURFACE);
        var biomes = world.registryAccess().lookupOrThrow(Registries.BIOME);
        var forest = biomes.getOrThrow(Biomes.FOREST);
        var river = biomes.getOrThrow(Biomes.RIVER);
        return new WorldGenRegion(world, cache(world, position, centre), step, centre) {

            @Override
            public Holder<Biome> getBiome(BlockPos pos) {

                return pos.getY() == position.getY() ? forest : river;
            }
        };
    }

    private static StaticCache2D<GenerationChunkHolder> cache(ServerLevel world, BlockPos position,
                                                              ChunkAccess centre) {

        int cx = position.getX() >> 4, cz = position.getZ() >> 4;
        return StaticCache2D.create(cx, cz, 8, (x, z) -> new GenerationChunkHolder(new ChunkPos(x, z)) {

            protected void addSaveDependency(java.util.concurrent.CompletableFuture<?> f) {

            }

            public int getTicketLevel() {

                return 0;
            }

            public int getQueueLevel() {

                return 0;
            }

            public ChunkAccess getChunkIfPresentUnchecked(ChunkStatus s) {

                if (Math.abs(x - cx) > 1 || Math.abs(z - cz) > 1) {
                    throw new AssertionError("Decoration escaped fixture");
                }

                return x == cx && z == cz ? centre : world.getChunk(x, z);
            }
        });
    }
}
