package com.whichonespink.rtg.generation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.LakeFeature;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

import net.fabricmc.loader.api.FabricLoader;

import com.whichonespink.rtg.WorldgenConfig;
import com.whichonespink.rtg.generation.protection.LakeExposure;

/**
 * Checks lake exposure scans, roof requirements and native placement suppression.
 *
 * <p>Recording probes protect footprint order and early exits. Generation-region fixtures compare
 * enclosed or bypassed lakes with native placement, including block output and random consumption.
 * Suppressed lakes must leave both the blocks and random source untouched.</p>
 */
public final class LakeExposureTest {

    public static void run(WorldGenRegion region) {

        footprint();
        roof(region);
        Path path = FabricLoader.getInstance().getConfigDir().resolve("rtg/worldgen.json5");
        try {
            String saved = Files.readString(path);
            try {
                placement(region, path);
            }
            finally {
                Files.writeString(path, saved);
                WorldgenConfig.load();
                GenerationPolicyFixture.capture(region.getLevel().getChunkSource().getGenerator());
            }
        }
        catch (IOException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void footprint() {

        var origin = new BlockPos(-17, 40, 23);
        for (int failure : new int[]{-1, 0, 7, 128, 255}) {
            var probe = new RoofProbe(origin, failure);
            check(LakeExposure.exposedLake(origin, probe) == (failure >= 0), "Exposure result");
            check(probe.calls == (failure < 0 ? 256 : failure + 1), "Footprint and early exit");
        }
    }

    private static final class RoofProbe implements BiPredicate<Integer, Integer> {

        private final BlockPos origin;
        private final int failure;
        private int calls;

        private RoofProbe(BlockPos origin, int failure) {

            this.origin = origin;
            this.failure = failure;
        }

        @Override
        public boolean test(Integer x, Integer z) {

            check(x == origin.getX() - 8 + calls / 16 && z == origin.getZ() - 8 + calls % 16,
                "X-major traversal and exact exclusive upper bounds");
            return calls++ != failure;
        }
    }

    private static void roof(WorldGenRegion region) {

        var origin = new BlockPos(56, 190, 56);
        for (int y = 190; y <= 240; y++) {
            region.getLevel().setBlock(origin.atY(y), Blocks.AIR.defaultBlockState(), 2);
        }

        region.getLevel().setBlock(origin.atY(193), Blocks.STONE.defaultBlockState(), 2);
        check(!LakeExposure.lakeRoof(region, origin, 56, 56), "Roof at origin plus three is insufficient");
        for (BlockState state : new BlockState[]{Blocks.STONE.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(),
            Blocks.OAK_LEAVES.defaultBlockState(), Blocks.WATER.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState()}) {
            region.getLevel().setBlock(origin.atY(194), state, 2);
            check(LakeExposure.lakeRoof(region, origin, 56, 56) == state.is(Blocks.STONE),
                "Roof boundary and excluded roof materials");
        }

        region.getLevel().setBlock(origin.atY(194), Blocks.STONE.defaultBlockState(), 2);
        region.getLevel().setBlock(origin.atY(195), Blocks.OAK_LOG.defaultBlockState(), 2);
        check(LakeExposure.lakeRoof(region, origin, 56, 56), "Search continues beneath excluded material");
    }

    private static void placement(WorldGenRegion region, Path path) throws IOException {

        // Bypass cases must have identical native writes and random state with either policy value.
        for (int scenario = 0; scenario < 3; scenario++) {
            WorldGenLevel world = region;
            BlockState fluid = Blocks.LAVA.defaultBlockState();
            int y = 40;
            if (scenario == 0) {
                fluid = Blocks.WATER.defaultBlockState();
                y = 64;
            }
            else if (scenario == 1) {
                world = region.getLevel();
                y = 64;
            }

            Result disabled = attempt(region, world, path, false, fluid, y, 80);
            Result enabled = attempt(region, world, path, true, fluid, y, 80);
            check(disabled.placed(), "Native bypass fixture places a lake");
            check(disabled.equals(enabled), "Bypass or enclosed lake retains native blocks and random consumption");
        }

        for (int y : new int[]{40, 63, 64}) {
            int top = y + 3;
            if (y == 64) {
                top = 80;
            }

            prepare(region, top);
            List<BlockState> before = snapshot(region);
            configure(path, true);
            RandomSource random = RandomSource.create(1234);
            boolean placed = lake(region, Blocks.LAVA.defaultBlockState(), y, random);
            check(!placed && before.equals(snapshot(region)), "Suppressed lake performs no block writes");
            check(random.nextLong() == RandomSource.create(1234).nextLong(),
                "Suppression does not consume native feature randomness");
        }
    }

    private static Result attempt(WorldGenRegion region, WorldGenLevel world, Path path, boolean suppress,
                                  BlockState fluid, int y, int top) throws IOException {

        prepare(region, top);
        configure(path, suppress);
        RandomSource random = RandomSource.create(1234);
        boolean placed = lake(world, fluid, y, random);
        return new Result(placed, random.nextLong(), snapshot(region));
    }

    private static boolean lake(WorldGenLevel world, BlockState fluid, int y, RandomSource random) {

        GenerationPolicyFixture.capture(world.getLevel().getChunkSource().getGenerator());
        var config = new LakeFeature.Configuration(BlockStateProvider.simple(fluid),
            BlockStateProvider.simple(Blocks.STONE), BlockPredicate.alwaysTrue(),
            BlockPredicate.alwaysTrue(), BlockPredicate.alwaysTrue());
        return Feature.LAKE.place(new FeaturePlaceContext<>(Optional.empty(), world,
            world.getLevel().getChunkSource().getGenerator(), random, new BlockPos(56, y, 56), config));
    }

    private static void configure(Path path, boolean suppress) throws IOException {

        Files.writeString(path, "{features:{suppress_exposed_lava_lakes:" + suppress + "}}");
        WorldgenConfig.load();
    }

    private static void prepare(WorldGenRegion region, int top) {

        for (int x = 47; x <= 64; x++) {
            for (int z = 47; z <= 64; z++) {
                for (int y = 20; y <= 240; y++) {
                    BlockState state = Blocks.AIR.defaultBlockState();
                    if (y <= top) {
                        state = Blocks.STONE.defaultBlockState();
                    }

                    region.getLevel().setBlock(new BlockPos(x, y, z), state, 2);
                }
            }
        }
    }

    private static List<BlockState> snapshot(WorldGenRegion region) {

        var states = new ArrayList<BlockState>();
        for (int x = 47; x <= 64; x++) {
            for (int z = 47; z <= 64; z++) {
                for (int y = 20; y <= 90; y++) {
                    states.add(region.getBlockState(new BlockPos(x, y, z)));
                }
            }
        }

        return states;
    }

    private record Result(boolean placed, long nextRandom, List<BlockState> blocks) {

    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
