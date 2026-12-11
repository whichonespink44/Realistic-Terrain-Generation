package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.feature.kopje.Kopjes;
import com.whichonespink.rtg.decoration.feature.kopje.RocksideVegetation;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;

public final class SavannaLandscapesTest {

    @GameTest
    public void treesAndKopjes(GameTestHelper test) {

        BlockPos origin = new BlockPos(0, 65, 0);
        for (var type : List.of(TreeType.ADANSONIA_DIGITATA, TreeType.QUALEA_GRANDIFLORA,
            TreeType.BRACHYSTEGIA_SPICIFORMIS, TreeType.SHOREA_EMERGENT, TreeType.SHOREA_UNDERSTOREY,
            TreeType.RHIZOPHORA_THICKET, TreeType.RHIZOPHORA_SPREADING)) {
            for (int seed = 0; seed < 12; seed++) {
                var world = new MushroomWorld(test);
                var variant = TreeBrushSettings.Variant.defaults(type);
                int height = seed % 2 == 0 ? type.min : type.max;
                test.assertTrue(type.generateBrush(world.level, origin, variant, height, new Random(seed)).success(),
                    "Tree must generate: " + type + " seed " + seed);
                test.assertTrue(world.writes > 50 && world.writes < 16000, "Bounded substantial tree");
                var repeated = new MushroomWorld(test);
                type.generateBrush(repeated.level, origin, variant, height, new Random(seed));
                test.assertTrue(world.blocks.equals(repeated.blocks), "Seed must reproduce tree");
                var blocked = new MushroomWorld(test);
                blocked.blocks.put(origin, Blocks.BEDROCK.defaultBlockState());
                test.assertTrue(!type.generateBrush(blocked.level, origin, variant, height, new Random(seed)).success()
                    && blocked.writes == 0, "Blocked trunk must not partially write");
            }
        }

        for (var type : List.of(TreeType.RHIZOPHORA_THICKET, TreeType.RHIZOPHORA_SPREADING)) {
            var wet = new MushroomWorld(test);
            wet.pond = true;
            var variant = TreeBrushSettings.Variant.defaults(type);
            test.assertTrue(type.generateBrush(wet.level, origin, variant, type.min, new Random(42)).success(),
                "Mangrove must root into shallow water from a bank");
            int wetRoots = 0;
            int buriedRoots = 0;
            int exposedRoots = 0;
            BlockPos rootObstacle = null;
            for (var entry : wet.blocks.entrySet()) {
                var state = entry.getValue();
                int y = entry.getKey().getY();
                if (state.is(Blocks.MUDDY_MANGROVE_ROOTS)) {
                    test.assertTrue(y <= 64, "Muddy roots must replace water or soil, not air");
                    if (y == 64) {
                        wetRoots++;
                    }
                    else {
                        buriedRoots++;
                        rootObstacle = entry.getKey();
                    }
                }
                else if (state.is(Blocks.MANGROVE_ROOTS)) {
                    test.assertTrue(y > 64, "Exposed root texture belongs above the pond");
                    exposedRoots++;
                }
            }

            test.assertTrue(wetRoots > 0 && buriedRoots > 0 && exposedRoots > 0,
                "Mangroves need muddy submerged and buried roots plus exposed arches");
            var obstructed = new MushroomWorld(test);
            obstructed.pond = true;
            obstructed.blocks.put(rootObstacle, Blocks.BEDROCK.defaultBlockState());
            test.assertTrue(!type.generateBrush(obstructed.level, origin, variant, type.min, new Random(42)).success()
                && obstructed.writes == 0, "Buried roots must not replace arbitrary solid blocks");
            var unloaded = new MushroomWorld(test);
            unloaded.loaded = false;
            test.assertTrue(!type.generateBrush(unloaded.level, origin, variant, type.min, new Random(42)).success()
                && unloaded.writes == 0, "Mangroves must reject unavailable chunks without reads");
        }

        var brush = Kopjes.create();
        for (int size = 2; size <= 6; size++) {
            var fixed = brush.withSettings(new PatchSettings(0, 1, size, size, 0, false,
                List.of(PatchMaterials.variant("andesite", 100))));
            var world = new MushroomWorld(test);
            test.assertTrue(Kopjes.place(world.level, origin, "minecraft:dark_forest", fixed, new Random(42)),
                "Complete outcrop should generate at size " + size);
            test.assertTrue(world.writes > 50 && world.writes < 5000, "Bounded outcrop footprint");
            for (var obstacle : List.of(Blocks.WATER, Blocks.CHEST, Blocks.OAK_LOG)) {
                var blocked = new MushroomWorld(test);
                blocked.blocks.put(origin.above(), obstacle.defaultBlockState());
                test.assertTrue(!Kopjes.place(blocked.level, origin, "minecraft:dark_forest", fixed, new Random(42))
                    && blocked.writes == 0, "Obstacles reject whole outcrop");
            }

            var edge = new MushroomWorld(test);
            edge.edge = true;
            test.assertTrue(!Kopjes.place(edge.level, origin, "minecraft:dark_forest", fixed, new Random(42))
                && edge.writes == 0, "Biome boundary rejects whole outcrop");
            var unloaded = new MushroomWorld(test);
            unloaded.loaded = false;
            test.assertTrue(!Kopjes.place(unloaded.level, origin, "minecraft:dark_forest", fixed, new Random(42))
                && unloaded.writes == 0, "Unsafe chunk must not be read");
        }

        for (var ground : List.of(Blocks.SAND, Blocks.RED_SAND, Blocks.DRIPSTONE_BLOCK)) {
            var source = Kopjes.create().withSettings(new PatchSettings(0, 1, 3, 3, 0, false,
                List.of(PatchMaterials.variant("dripstone_block", 100))));
            String id = BuiltInRegistries.BLOCK.getKey(ground).toString();
            var distribution = source.distribution();
            var selected = new Brush(source.id(), source.name(), source.type(), true,
                new BrushDistribution(distribution.attempts(), distribution.patchScale(), distribution.patchStrength(),
                    distribution.target(), distribution.filters().ground(List.of(id))), source.settings());
            var world = new MushroomWorld(test);
            world.substrate = ground.defaultBlockState();
            world.blocks.clear();
            test.assertTrue(Kopjes.place(world.level, origin, "minecraft:dark_forest", selected, new Random(42)),
                "Selected substrate must support the complete kopje: " + id);
            var unselected = new MushroomWorld(test);
            unselected.substrate = ground.defaultBlockState();
            unselected.blocks.clear();
            test.assertTrue(!Kopjes.place(unselected.level, origin, "minecraft:dark_forest", source, new Random(42))
                && unselected.writes == 0, "Unselected substrate must retain previous rejection");
            for (var obstacle : List.of(Blocks.WATER, Blocks.CHEST, Blocks.OAK_LOG)) {
                var blocked = new MushroomWorld(test);
                blocked.substrate = ground.defaultBlockState();
                blocked.blocks.clear();
                blocked.blocks.put(origin.above(), obstacle.defaultBlockState());
                test.assertTrue(!Kopjes.place(blocked.level, origin, "minecraft:dark_forest", selected, new Random(42))
                    && blocked.writes == 0, "Selected ground must not bypass obstacle checks");
            }
        }

        var empty = new MushroomWorld(test);
        test.assertTrue(!RocksideVegetation.nearRock(empty.level, origin), "Ordinary soil is not a rockside");
        empty.blocks.put(origin.offset(4, 2, 0), Blocks.ANDESITE.defaultBlockState());
        test.assertTrue(RocksideVegetation.nearRock(empty.level, origin), "Exposed stone attracts rockside vegetation");
        empty.blocks.clear();
        empty.blocks.put(origin.offset(4, -2, 0), Blocks.ANDESITE.defaultBlockState());
        test.assertTrue(!RocksideVegetation.nearRock(empty.level, origin), "Buried stone does not attract vegetation");
        test.succeed();
    }

    private static final class MushroomWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private final Holder<Biome> forest;
        private final Holder<Biome> plains;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private BlockState substrate = Blocks.GRASS_BLOCK.defaultBlockState();
        private boolean edge;
        private boolean pond;
        private boolean loaded = true;
        private int writes;

        private MushroomWorld(GameTestHelper test) {

            var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
            forest = registry.getOrThrow(Biomes.DARK_FOREST);
            plains = registry.getOrThrow(Biomes.PLAINS);
            blocks.put(new BlockPos(0, 64, 0), Blocks.GRASS_BLOCK.defaultBlockState());
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getHeight" -> 65;
                case "getSeed" -> 42L;
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk", "isInsideBuildHeight" -> loaded;
                case "getBiome" -> {
                    if (edge && ((BlockPos) args[0]).getX() > 0) {
                        yield plains;
                    }

                    yield forest;
                }
                case "getBlockState" -> {
                    if (!loaded) {
                        throw new AssertionError("Read outside loaded area");
                    }

                    BlockPos p = (BlockPos) args[0];
                    BlockState fallback = Blocks.AIR.defaultBlockState();
                    if (pond && p.getY() == 64) {
                        fallback = Blocks.WATER.defaultBlockState();
                    }
                    else if (p.getY() <= 64) {
                        fallback = substrate;
                    }

                    yield blocks.getOrDefault(p, fallback);
                }
                case "setBlock" -> {
                    blocks.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                    writes++;
                    yield true;
                }
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }
    }
}
