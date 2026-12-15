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
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CreakingHeartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.CreakingHeartState;

import com.whichonespink.rtg.decoration.brush.helper.PatchMaterials;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.feature.moss.HangingMoss;
import com.whichonespink.rtg.decoration.feature.tree.helper.TreeCanvas;
import com.whichonespink.rtg.decoration.feature.tree.species.quercus.TreeQuercusFalcata;

public final class PaleGardenDecorationTest {

    @GameTest
    public void hangingMoss(GameTestHelper test) {

        var origin = new BlockPos(0, 65, 0);
        var patch = new PatchSettings(0, 1, 4, 4, 0, false,
            List.of(PatchMaterials.variant("pale_hanging_moss", 100)));
        var brush = HangingMoss.create().withSettings(patch);
        var world = new MossWorld(test);
        world.blocks.put(origin.above(8), Blocks.PALE_OAK_LEAVES.defaultBlockState());
        test.assertTrue(HangingMoss.place(world.level, origin, "minecraft:pale_garden", brush,
            new Random(42)), "Moss should hang beneath the canopy");
        test.assertTrue(world.writes == 4, "Authored length must be respected");
        for (int y = 4; y <= 7; y++) {
            var state = world.blocks.get(origin.above(y));
            test.assertTrue(state.is(Blocks.PALE_HANGING_MOSS)
                && state.getValue(BlockStateProperties.TIP) == (y == 4), "Only the bottom is a tip");
            test.assertTrue(state.canSurvive(world.level, origin.above(y)), "Every moss block must survive");
        }

        var bare = new MossWorld(test);
        test.assertTrue(!HangingMoss.place(bare.level, origin, "minecraft:pale_garden", brush,
            new Random(42)) && bare.writes == 0, "Open ground must remain free of floating moss");
        var blocked = new MossWorld(test);
        blocked.blocks.put(origin.above(5), Blocks.FERN.defaultBlockState());
        blocked.blocks.put(origin.above(8), Blocks.PALE_OAK_LEAVES.defaultBlockState());
        test.assertTrue(!HangingMoss.place(blocked.level, origin, "minecraft:pale_garden", brush,
            new Random(42)) && blocked.writes == 0, "Existing vegetation must remain untouched");
        var unloaded = new MossWorld(test);
        unloaded.loaded = false;
        test.assertTrue(!HangingMoss.place(unloaded.level, origin, "minecraft:pale_garden", brush,
            new Random(42)) && unloaded.writes == 0, "Unloaded ground must not be read");
        test.succeed();
    }

    @GameTest
    public void naturalHearts(GameTestHelper test) {

        var random = new Random(42);
        int hearts = 0;
        for (int attempt = 0; attempt < 1000; attempt++) {
            var canvas = TreeCanvas.plan(BlockPos.ZERO, 12);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    for (int y = 0; y < 5; y++) {
                        canvas.put(new BlockPos(x, y, z), Blocks.PALE_OAK_LOG.defaultBlockState());
                    }
                }
            }

            canvas.addCreakingHeart(random);
            int count = 0;
            for (var entry : canvas.plannedBlocks().entrySet()) {
                if (entry.getValue().is(Blocks.CREAKING_HEART)) {
                    count++;
                    test.assertTrue(entry.getValue().getValue(CreakingHeartBlock.NATURAL)
                            && entry.getValue().getValue(CreakingHeartBlock.STATE) == CreakingHeartState.DORMANT,
                        "Hearts must retain vanilla natural state");
                    for (Direction direction : Direction.values()) {
                        test.assertTrue(canvas.getBlockState(entry.getKey().relative(direction)).is(Blocks.PALE_OAK_LOG),
                            "Heart must be fully enclosed");
                    }
                }
            }

            test.assertTrue(count <= 1, "At most one heart per tree");
            hearts += count;
        }

        test.assertTrue(hearts >= 70 && hearts <= 130, "Expected approximately ten percent: " + hearts);
        var narrow = TreeCanvas.plan(BlockPos.ZERO, 8);
        for (int y = 0; y < 6; y++) {
            narrow.put(new BlockPos(0, y, 0), Blocks.PALE_OAK_LOG.defaultBlockState());
        }

        narrow.put(new BlockPos(1, 1, 0), Blocks.FERN.defaultBlockState());
        var before = narrow.plannedBlocks();
        narrow.addCreakingHeart(new GuaranteedHeartRandom());
        test.assertTrue(narrow.plannedBlocks().equals(before),
            "Blocked root flares must leave the entire tree and plant unchanged");
        var tree = new TreeQuercusFalcata();
        tree.setLogBlock(Blocks.PALE_OAK_LOG.defaultBlockState());
        tree.setBranchBlock(Blocks.PALE_OAK_LOG.defaultBlockState());
        tree.setLeavesBlock(Blocks.PALE_OAK_LEAVES.defaultBlockState());
        tree.setTrunkSize(10).setCrownSize(10);
        var canopy = TreeCanvas.plan(BlockPos.ZERO, 24);
        test.assertTrue(tree.generate(canopy, new Random(42), BlockPos.ZERO), "Authored canopy must generate");
        canopy.coverExposedBaseEnds(Blocks.PALE_OAK_LOG, Blocks.PALE_OAK_WOOD, 10);
        canopy.addCreakingHeart(new GuaranteedHeartRandom());
        int eligible = 0;
        for (var state : canopy.plannedBlocks().values()) {
            if (state.is(Blocks.CREAKING_HEART)) {
                eligible++;
            }
        }

        test.assertTrue(eligible == 1, "The authored tree shape must contain an enclosed heart site");
        test.succeed();
    }

    private static final class GuaranteedHeartRandom extends Random {

        @Override
        public float nextFloat() {

            return 0;
        }
    }

    private static final class MossWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private final Holder<Biome> forest;
        private final Holder<Biome> plains;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private boolean edge;
        private boolean loaded = true;
        private int writes;

        private MossWorld(GameTestHelper test) {

            var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
            forest = registry.getOrThrow(Biomes.PALE_GARDEN);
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
