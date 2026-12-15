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
import net.minecraft.world.level.block.state.properties.BambooLeaves;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.feature.bamboo.Bamboo;

public final class BambooBrushTest {

    @GameTest
    public void bambooColumns(GameTestHelper test) {

        BlockPos origin = new BlockPos(0, 65, 0);
        for (int height : List.of(1, 7, 14, 20, 32)) {
            var brush = Bamboo.create().withSettings(new PatchSettings(0, 1, height, height, 0, false,
                List.of(PatchMaterials.variant("bamboo", 100))));
            var world = new MushroomWorld(test);
            test.assertTrue(Bamboo.place(world.level, origin, "minecraft:dark_forest", brush, new Random(42)),
                "Bamboo must generate at height " + height);
            test.assertTrue(world.writes == height, "Exact configured height");
            test.assertTrue(world.blocks.get(origin.above(height - 1)).getValue(BlockStateProperties.STAGE) == 1,
                "Mature tip stops growth");
            test.assertTrue(world.blocks.get(origin.above(height - 1)).getValue(BlockStateProperties.BAMBOO_LEAVES)
                == BambooLeaves.LARGE, "Leafy bamboo tip");
            var blocked = new MushroomWorld(test);
            blocked.blocks.put(origin.above(height - 1), Blocks.OAK_LEAVES.defaultBlockState());
            test.assertTrue(!Bamboo.place(blocked.level, origin, "minecraft:dark_forest", brush, new Random(42))
                && blocked.writes == 0, "Occupied column remains untouched");
            var unloaded = new MushroomWorld(test);
            unloaded.loaded = false;
            test.assertTrue(!Bamboo.place(unloaded.level, origin, "minecraft:dark_forest", brush, new Random(42)),
                "Unloaded area rejected");
        }

        var invalid = Bamboo.create().withSettings(new PatchSettings(0, 1, 8, 8, 0, false,
            List.of(PatchMaterials.variant("stone", 100))));
        var world = new MushroomWorld(test);
        test.assertTrue(!Bamboo.place(world.level, origin, "minecraft:dark_forest", invalid, new Random(42))
            && world.writes == 0, "Non-bamboo materials rejected");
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
                    yield blocks.getOrDefault(p, p.getY() <= 64 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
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
