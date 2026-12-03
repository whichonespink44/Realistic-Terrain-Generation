package com.whichonespink.rtg.decoration.helper;

import com.whichonespink.rtg.config.GenerationPolicies;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunctions;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.brush.helper.UnderwaterPlacement;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;
import com.whichonespink.rtg.decoration.feature.boulder.RiverStones;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.generation.noise.RiverRouting;

/**
 * Exercises shared tunnel queries and underwater brush dispatch beneath a different surface biome.
 */
public final class UndergroundRiverColumnsTest {

    private static final class World implements InvocationHandler {

        private final GameTestHelper test;
        private final WorldGenLevel level;
        private final Map<BlockPos, BlockState> changed = new HashMap<>();
        private int reads;
        private boolean bank;
        private boolean gap;
        private String river = "minecraft:river";

        private World(GameTestHelper test) {

            this.test = test;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        private BlockState block(BlockPos pos) {

            reads++;
            if (changed.containsKey(pos)) {
                return changed.get(pos);
            }

            int y = pos.getY();
            if (gap && y == 58) {
                return Blocks.AIR.defaultBlockState();
            }

            if (bank && pos.getX() == 2 && y <= 63) {
                return Blocks.STONE.defaultBlockState();
            }

            if (y <= 55 || y >= 78 && y <= 110) {
                return Blocks.STONE.defaultBlockState();
            }

            if (y <= 62) {
                return Blocks.WATER.defaultBlockState();
            }

            return Blocks.AIR.defaultBlockState();
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "getSeaLevel" -> 63;
                case "getHeight" -> 111;
                case "hasChunk" -> true;
                case "getSeed" -> 1234L;
                case "getBlockState" -> block((BlockPos) args[0]);
                case "getFluidState" -> block((BlockPos) args[0]).getFluidState();
                case "getBiome" -> test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME)
                    .getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(biome((BlockPos) args[0]))));
                case "setBlock" -> write((BlockPos) args[0], (BlockState) args[1]);
                default -> throw new AssertionError("Unexpected access: " + method.getName());
            };
        }

        private String biome(BlockPos pos) {

            if (pos.getY() < 60) {
                return "minecraft:dripstone_caves";
            }

            if (pos.getY() <= 65) {
                return river;
            }

            return "minecraft:plains";
        }

        private boolean write(BlockPos pos, BlockState state) {

            test.assertTrue(pos.getY() == 56, "Decorations target the tunnel bed, not the mountain");
            changed.put(pos.immutable(), state);
            return true;
        }

        private ChunkDecorationContext frame() {

            var zero = DensityFunctions.constant(0);
            var routing = new RiverRouting(zero, zero, zero, zero, DensityFunctions.constant(-1));
            var sampler = new Climate.Sampler(zero, zero, zero, zero, zero, routing, List.of());
            var frame = new ChunkDecorationContext(RecipeBook.empty(), level, BlockPos.ZERO,
                GenerationPolicies.directorsCut());
            frame.riverColumns = new UndergroundRiverColumns(level, BlockPos.ZERO, sampler);
            return frame;
        }
    }

    private static UnderwaterSettings settings(int depth, int bank) {

        return new UnderwaterSettings(0, 1, 1, 1, 1, 1, 1, depth, bank,
            List.of(new WeightedBlock("minecraft:cobblestone", 100)));
    }

    private static boolean plan(WorldGenLevel world, BlockPos position, UnderwaterSettings settings,
                                BlockState state, int size, Random random, Map<BlockPos, BlockState> plan) {

        plan.put(position, state);
        return true;
    }

    @GameTest
    public void cacheAndDispatch(GameTestHelper test) {

        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            for (String biome : List.of("minecraft:river", "minecraft:frozen_river")) {
                var world = new World(test);
                world.river = biome;
                var frame = world.frame();
                ChunkDecorationContext.CURRENT.set(frame);
                var column = UndergroundRiverColumns.get(world.level, 0, 0);
                test.assertTrue(column != null && column.bed().getY() == 55 && column.biome().equals(biome),
                    "River ownership comes from the water rather than the cave bed");
                int reads = world.reads;
                for (int n = 0; n < 100; n++) {
                    test.assertTrue(UndergroundRiverColumns.get(world.level, 0, 0) == column,
                        "Repeated queries share a column");
                }

                test.assertTrue(world.reads == reads, "Cache hits perform no block reads");
                test.assertTrue(UndergroundRiverColumns.get(world.level, 10000, 0) == null && world.reads == reads,
                    "Out-of-region probes perform no world reads");
                test.assertTrue(!UnderwaterPlacement.matchesBiome(world.level, new BlockPos(0, 56, 0),
                    "minecraft:dripstone_caves"), "Cave ownership doesn't leak into the water footprint");
                var brush = RiverStones.create().distribution(new BrushDistribution(4, 64, 0));
                BrushExecutor.execute(frame, biome, brush, List.of());
                test.assertTrue(!world.changed.isEmpty(), "Actual underwater brush dispatch reaches the tunnel bed");
                test.assertTrue(frame.brush == null, "Dispatch clears the active brush");
            }

            var world = new World(test);
            world.gap = true;
            var frame = world.frame();
            ChunkDecorationContext.CURRENT.set(frame);
            test.assertTrue(UndergroundRiverColumns.get(world.level, 0, 0) == null, "Floating water has no bed");
            int reads = world.reads;
            test.assertTrue(UndergroundRiverColumns.get(world.level, 0, 0) == null && world.reads == reads,
                "Absent columns are cached too");
            var other = new World(test);
            test.assertTrue(UndergroundRiverColumns.get(other.level, 0, 0) == null, "Contexts don't cross worlds");
            ChunkDecorationContext.CURRENT.set(other.frame());
            test.assertTrue(UndergroundRiverColumns.get(other.level, 0, 0) != null,
                "A new pass doesn't inherit a missing bed from the previous world");
        }
        finally {
            ChunkDecorationContext.CURRENT.set(previous);
        }

        test.succeed();
    }

    @GameTest
    public void placementLimits(GameTestHelper test) {

        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            for (int variant = 0; variant < 4; variant++) {
                var world = new World(test);
                world.bank = variant == 3;
                ChunkDecorationContext.CURRENT.set(world.frame());
                int depth = variant == 1 ? 3 : 40;
                int bank = variant >= 2 ? 2 : 0;
                var brush = RiverStones.create().withSettings(settings(depth, bank));
                boolean changed = UnderwaterPlacement.place(world.level, new BlockPos(0, 56, 0),
                    "minecraft:river", brush, new Random(1), UndergroundRiverColumnsTest::plan);
                test.assertTrue(changed == (variant == 0 || variant == 3),
                    "Depth and nearby dry ledges constrain placement without treating the roof as a bank");
            }

            var world = new World(test);
            ChunkDecorationContext.CURRENT.set(world.frame());
            var filter = new PlacementFilter(56, 56, 0, List.of("minecraft:stone"));
            test.assertTrue(filter.allows(world.level, new BlockPos(0, 56, 0), true),
                "Height, substrate and step filters use the underground bed");
            test.assertTrue(!filter.allows(world.level, new BlockPos(0, 57, 0), true), "Height limit remains enforced");
            world.changed.put(new BlockPos(1, 55, 0), Blocks.WATER.defaultBlockState());
            ChunkDecorationContext.CURRENT.set(world.frame());
            test.assertTrue(!filter.allows(world.level, new BlockPos(0, 56, 0), true),
                "A lower neighbouring bed exceeds the configured step limit");
        }
        finally {
            ChunkDecorationContext.CURRENT.set(previous);
        }

        test.succeed();
    }
}
