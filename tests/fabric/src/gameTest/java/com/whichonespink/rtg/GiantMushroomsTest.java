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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.feature.mushroom.GiantMushrooms;
import com.whichonespink.rtg.decoration.feature.tree.TreeType;
import com.whichonespink.rtg.decoration.feature.tree.settings.TreeBrushSettings;

public final class GiantMushroomsTest {

    @GameTest
    public void completeFootprints(GameTestHelper test) {

        var origin = new BlockPos(0, 65, 0);
        for (String material : List.of("brown_mushroom_block", "red_mushroom_block")) {
            var patch = new PatchSettings(0, 1, 5, 5, 0, false,
                List.of(PatchMaterials.variant(material, 100)));
            var brush = GiantMushrooms.create().withSettings(patch);
            var world = new MushroomWorld(test);
            test.assertTrue(GiantMushrooms.place(world.level, origin, "minecraft:dark_forest", brush,
                new Random(42)), "Clear ground should produce a complete mushroom");
            test.assertTrue(world.blocks.get(origin).is(Blocks.MUSHROOM_STEM), "Stem starts above ground");
            test.assertTrue(!world.blocks.get(origin).getValue(BlockStateProperties.UP),
                "Internal stem faces must be hidden");
            boolean red = material.equals("red_mushroom_block");
            var type = red ? TreeType.GIANT_RED_MUSHROOM : TreeType.GIANT_BROWN_MUSHROOM;
            var specimen = new MushroomWorld(test);
            var variant = TreeBrushSettings.Variant.defaults(type);
            test.assertTrue(type.generateBrush(specimen.level, origin, variant, 5, new Random(42)).success(),
                "Nursery generator must create a specimen");
            test.assertTrue(specimen.blocks.equals(world.blocks), "Nursery and brush geometry must match exactly");
            int expected = red ? 38 : 50;
            test.assertTrue(world.writes == expected, "Complete cap and stem: " + world.writes);
            for (var obstacle : List.of(Blocks.OAK_LEAVES, Blocks.STONE, Blocks.WATER, Blocks.FERN)) {
                var blocked = new MushroomWorld(test);
                blocked.blocks.put(origin.offset(1, 5, 0), obstacle.defaultBlockState());
                test.assertTrue(!GiantMushrooms.place(blocked.level, origin, "minecraft:dark_forest", brush,
                    new Random(42)) && blocked.writes == 0, "Blocked caps must leave no partial mushroom");
            }

            var boundary = new MushroomWorld(test);
            boundary.edge = true;
            test.assertTrue(!GiantMushrooms.place(boundary.level, origin, "minecraft:dark_forest", brush,
                new Random(42)) && boundary.writes == 0, "Biome boundaries reject the whole footprint");
            var unloaded = new MushroomWorld(test);
            unloaded.loaded = false;
            test.assertTrue(!GiantMushrooms.place(unloaded.level, origin, "minecraft:dark_forest", brush,
                new Random(42)) && unloaded.writes == 0, "Unloaded ground must not be accessed");
        }

        test.succeed();
    }

    private static final class MushroomWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private final Holder<Biome> forest;
        private final Holder<Biome> plains;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private boolean edge;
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
                case "getHeight" -> 72;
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

                    yield blocks.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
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
