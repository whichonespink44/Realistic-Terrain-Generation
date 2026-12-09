package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverage;
import com.whichonespink.rtg.decoration.feature.snow.SnowCoverageSettings;
import com.whichonespink.rtg.decoration.feature.snow.SnowLayers;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

public final class SnowCoverageTest {

    @GameTest
    public void coverage(GameTestHelper test) {

        var settings = new SnowCoverageSettings(true, .8, 24);
        var brush = SnowLayers.create();
        test.assertTrue(!SnowCoverage.handles(brush), "Legacy snow brushes must remain scattered");
        var patch = brush.settings(PatchSettings.class).snowCoverage(settings);
        var roundTrip = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(patch), PatchSettings.class);
        test.assertTrue(roundTrip.equals(patch) && roundTrip.samples(12).snowCoverage().equals(settings),
            "Coverage must survive saving and unrelated edits");
        brush = brush.withSettings(patch);
        var world = new SnowWorld(test);
        var frame = new ChunkDecorationContext(RecipeBook.empty(), world.level, BlockPos.ZERO,
            GenerationPolicies.directorsCut());
        BrushExecutor.execute(frame, "minecraft:snowy_taiga", brush, List.of());
        test.assertTrue(frame.snowCoverage.size() == 1 && world.writes == 0,
            "Coverage must be queued once, not run as scattered attempts");
        int covered = 0;
        int transitions = 0;
        for (int x = -128; x < 128; x++) {
            for (int z = -128; z < 128; z++) {
                boolean value = SnowCoverage.covered(42, x, z, settings);
                if (value) {
                    covered++;
                }

                if (value != SnowCoverage.covered(42, x + 1, z, settings)) {
                    transitions++;
                }

                test.assertTrue(!SnowCoverage.covered(42, x, z, new SnowCoverageSettings(true, 0, 24))
                        && SnowCoverage.covered(42, x, z, new SnowCoverageSettings(true, 1, 24)),
                    "Coverage endpoints must mean none and full");
            }
        }

        test.assertTrue(covered > 45000 && covered < 65536 && transitions < 5000,
            "Initial coverage must be high with coherent gaps: " + covered + ", edges " + transitions);
        var pos = new BlockPos(0, 65, 0);
        world.blocks.put(pos.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        world.blocks.put(pos.above(5), Blocks.SPRUCE_LEAVES.defaultBlockState());
        test.assertTrue(pos.equals(SnowCoverage.ground(world.level, 0, 0)), "Find ground beneath leaves");
        test.assertTrue(SnowCoverage.place(world.level, pos), "Cold bare ground should receive snow");
        test.assertTrue(world.blocks.get(pos.below()).getValue(BlockStateProperties.SNOWY), "Set snowy substrate");
        test.assertTrue(SnowCoverage.place(world.level, pos, 3)
                && world.blocks.get(pos).getValue(BlockStateProperties.LAYERS) == 3,
            "Existing thin snow must thicken to the target, not add the target");
        test.assertTrue(!SnowCoverage.place(world.level, pos, 3), "Equal snow thickness needs no write");
        var thick = Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 5);
        world.blocks.put(pos, thick);
        test.assertTrue(!SnowCoverage.place(world.level, pos, 2) && world.blocks.get(pos).equals(thick),
            "Existing snow must retain its thickness");
        for (var state : List.of(Blocks.FERN.defaultBlockState(), Blocks.SWEET_BERRY_BUSH.defaultBlockState(),
            Blocks.MOSS_CARPET.defaultBlockState(), Blocks.WATER.defaultBlockState())) {
            world.blocks.put(pos, state);
            test.assertTrue(!SnowCoverage.place(world.level, pos, 8) && world.blocks.get(pos).equals(state),
                "Occupied positions must remain unchanged");
        }

        world.blocks.remove(pos);
        world.cold = false;
        test.assertTrue(!SnowCoverage.place(world.level, pos), "Warm ground must remain bare");
        world.cold = true;
        world.light = 15;
        test.assertTrue(!SnowCoverage.place(world.level, pos), "Bright block light prevents snow");
        world.light = 0;
        for (var obstacle : List.of(Blocks.OAK_PLANKS, Blocks.SPRUCE_LOG, Blocks.COBBLESTONE)) {
            world.blocks.put(pos.above(3), obstacle.defaultBlockState());
            test.assertTrue(SnowCoverage.ground(world.level, 0, 0) == null, "Do not search through roofs or timber");
        }

        var complete = new SnowWorld(test);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                complete.blocks.put(new BlockPos(x, 64, z), Blocks.GRASS_BLOCK.defaultBlockState());
                if (x < 8) {
                    complete.blocks.put(new BlockPos(x, 70, z), Blocks.SPRUCE_LEAVES.defaultBlockState());
                }
                else {
                    complete.blocks.put(new BlockPos(x, 65, z), Blocks.SNOW.defaultBlockState());
                }
            }
        }

        var fullBrush = brush.withSettings(patch.minSize(2).maxSize(4).snowCoverage(new SnowCoverageSettings(true, 1, 24)));
        var fullFrame = new ChunkDecorationContext(RecipeBook.empty(), complete.level, BlockPos.ZERO,
            GenerationPolicies.directorsCut());
        BrushExecutor.execute(fullFrame, "minecraft:snowy_taiga", fullBrush, List.of());
        complete.blocks.put(pos, Blocks.FERN.defaultBlockState());
        var previous = ChunkDecorationContext.CURRENT.get();
        ChunkDecorationContext.CURRENT.set(fullFrame);
        try {
            SnowCoverage.finish(fullFrame, test.getLevel().getChunkAt(BlockPos.ZERO), test.getLevel().structureManager());
        }
        finally {
            if (previous == null) {
                ChunkDecorationContext.CURRENT.remove();
            }
            else {
                ChunkDecorationContext.CURRENT.set(previous);
            }
        }

        int snow = 0;
        int thicknesses = 0;
        for (var entry : complete.blocks.entrySet()) {
            if (entry.getValue().is(Blocks.SNOW)) {
                test.assertTrue(entry.getKey().getX() >= 0 && entry.getKey().getX() < 16
                    && entry.getKey().getZ() >= 0 && entry.getKey().getZ() < 16, "Writes stay in the chunk");
                int layers = entry.getValue().getValue(BlockStateProperties.LAYERS);
                test.assertTrue(layers >= 2 && layers <= 4, "Coverage uses the authored thickness range");
                thicknesses |= 1 << layers;
                snow++;
            }
        }

        test.assertTrue(thicknesses == 28, "Coverage produces all three configured thicknesses");
        test.assertTrue(snow == 255 && complete.blocks.get(pos).is(Blocks.FERN)
                && fullFrame.snowCoverage.isEmpty() && fullFrame.brush == null,
            "Deferred pass covers every eligible column and preserves later plants: " + snow);
        test.succeed();
    }

    private static final class SnowWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private final Holder<Biome> snowy;
        private final Holder<Biome> warm;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private boolean cold = true;
        private int light;
        private int writes;

        private SnowWorld(GameTestHelper test) {

            var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
            snowy = registry.getOrThrow(Biomes.SNOWY_TAIGA);
            warm = registry.getOrThrow(Biomes.DESERT);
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
                case "getSeaLevel" -> 63;
                case "hasChunk", "isInsideBuildHeight" -> true;
                case "getBiome" -> cold ? snowy : warm;
                case "getBrightness" -> light;
                case "getBlockState" -> blocks.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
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
