package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.google.gson.JsonParser;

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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowDeposits;
import com.whichonespink.rtg.decoration.feature.snow.PowderSnowSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.rule.GrovePowderSnowRules;

public final class PowderSnowDepositsTest {

    @GameTest
    public void deposits(GameTestHelper test) {

        var brush = PowderSnowDeposits.create();
        var settings = new PowderSnowSettings(4, 3);
        var restored = RecipeBook.GSON.fromJson(RecipeBook.GSON.toJson(settings), PowderSnowSettings.class);
        test.assertTrue(settings.equals(restored), "Settings survive JSON round trips");
        test.assertTrue(new PowderSnowSettings(99, 99).equals(new PowderSnowSettings(4, 3)),
            "Search and deposit dimensions remain bounded");
        test.assertTrue(PowderSnowDeposits.intersects(new BlockPos(0, 64, 0), settings,
            new BoundingBox(-2, 68, -2, 2, 70, 2)), "Structure roofs protect the floor beneath them");
        test.assertTrue(!PowderSnowDeposits.intersects(new BlockPos(0, 64, 0), settings,
            new BoundingBox(5, 68, 5, 8, 70, 8)), "Unrelated structures do not block deposits");
        var world = new DepositWorld(test);
        var origin = new BlockPos(0, 65, 0);
        test.assertTrue(PowderSnowDeposits.place(world.level, origin, "minecraft:grove",
            brush.withSettings(settings), new Random(42)), "Buried deposits should place in solid ground");
        for (var entry : world.blocks.entrySet()) {
            if (entry.getValue().is(Blocks.POWDER_SNOW)) {
                var pos = entry.getKey();
                test.assertTrue(pos.getY() < 64, "The outdoor walking surface must remain solid");
                for (Direction direction : Direction.values()) {
                    test.assertTrue(!world.state(pos.relative(direction)).isAir(), "No exposed side or underside");
                }
            }
        }

        world.blocks.clear();
        world.cliff = true;
        PowderSnowDeposits.place(world.level, origin, "minecraft:grove", brush.withSettings(settings), new Random(42));
        for (var entry : world.blocks.entrySet()) {
            if (entry.getValue().is(Blocks.POWDER_SNOW)) {
                test.assertTrue(entry.getKey().getX() < -1, "Cliff faces retain a solid side wall");
            }
        }

        world.cliff = false;
        var buried = brush.withSettings(new PowderSnowSettings(2, 1));
        world.blocks.clear();
        world.blocks.put(new BlockPos(0, 65, 0), Blocks.FERN.defaultBlockState());
        PowderSnowDeposits.place(world.level, origin, "minecraft:grove", buried, new Random(1));
        test.assertTrue(world.state(new BlockPos(0, 64, 0)).is(Blocks.SNOW_BLOCK), "Keep the substrate below plants");
        world.blocks.clear();
        world.blocks.put(new BlockPos(0, 65, 0), Blocks.WATER.defaultBlockState());
        PowderSnowDeposits.place(world.level, origin, "minecraft:grove", buried, new Random(1));
        test.assertTrue(world.state(new BlockPos(0, 64, 0)).is(Blocks.SNOW_BLOCK), "Keep the substrate below fluids");
        world.blocks.clear();
        test.assertTrue(!PowderSnowDeposits.place(world.level, origin, "minecraft:desert", buried, new Random(1)),
            "The brush must respect biome boundaries");
        world.loaded = false;
        test.assertTrue(!PowderSnowDeposits.place(world.level, origin, "minecraft:grove", buried, new Random(1)),
            "Unloaded chunks are never accessed");
        test.succeed();
    }

    @GameTest
    public void chunkEdges(GameTestHelper test) {

        var world = new DepositWorld(test);
        var previous = ChunkDecorationContext.CURRENT.get();
        try {
            for (int chunkX : new int[]{-1, 0}) {
                for (int chunkZ : new int[]{-1, 0}) {
                    var chunkOrigin = new BlockPos(chunkX * 16, 0, chunkZ * 16);
                    var frame = new ChunkDecorationContext(RecipeBook.empty(), world.level, chunkOrigin,
                        GenerationPolicies.directorsCut());
                    ChunkDecorationContext.CURRENT.set(frame);
                    var brush = PowderSnowDeposits.create().withSettings(new PowderSnowSettings(4, 2));
                    for (int dx : new int[]{0, 15}) {
                        for (int dz : new int[]{0, 15}) {
                            world.blocks.clear();
                            boolean placed = PowderSnowDeposits.place(world.level, chunkOrigin.offset(dx, 65, dz),
                                "minecraft:grove", brush, new Random(42));
                            test.assertTrue(placed, "Valid deposits still place at chunk corners");
                            for (BlockPos pos : world.blocks.keySet()) {
                                test.assertTrue(Math.floorDiv(pos.getX(), 16) == chunkX
                                        && Math.floorDiv(pos.getZ(), 16) == chunkZ,
                                    "Deposit footprints stay within the decorating chunk, including negative coordinates");
                            }
                        }
                    }

                    world.blocks.clear();
                    frame.structures = test.getLevel().structureManager();
                    long key = ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
                    frame.powderSnowStructures.put(key, List.of(new BoundingBox(chunkX * 16, 60, chunkZ * 16,
                        chunkX * 16 + 15, 75, chunkZ * 16 + 15)));
                    test.assertTrue(!PowderSnowDeposits.place(world.level, chunkOrigin.offset(0, 65, 0),
                            "minecraft:grove", PowderSnowDeposits.create(), new Random(42)),
                        "Structure protection still rejects deposits at the boundary");
                    test.assertTrue(frame.powderSnowStructures.size() == 1,
                        "No neighbouring structure lookup should be attempted");
                }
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
    public void surfaceRules(GameTestHelper test) {

        String powder = "{\"type\":\"minecraft:block\",\"result_state\":{\"Name\":\"minecraft:powder_snow\"}}";
        String condition = "{\"type\":\"minecraft:condition\",\"if_true\":{\"type\":\"minecraft:biome\",\"biome_is\":%s},\"then_run\":" + powder + "}";
        for (String ids : new String[]{"\"minecraft:grove\"", "[\"minecraft:grove\"]"}) {
            var grove = JsonParser.parseString(String.format(condition, ids)).getAsJsonObject();
            GrovePowderSnowRules.apply(grove);
            test.assertTrue(grove.toString().contains("minecraft:snow_block")
                && !grove.toString().contains("minecraft:powder_snow"), "Replace Grove powder with solid snow");
        }

        var slopes = JsonParser.parseString(String.format(condition, "\"minecraft:snowy_slopes\"")).getAsJsonObject();
        String original = slopes.toString();
        GrovePowderSnowRules.apply(slopes);
        test.assertTrue(original.equals(slopes.toString()), "Other biomes retain their original rules");
        test.succeed();
    }

    private static final class DepositWorld implements InvocationHandler {

        private final WorldGenLevel level;
        private final Holder<Biome> biome;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private boolean cliff;
        private boolean loaded = true;

        private DepositWorld(GameTestHelper test) {

            biome = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.GROVE);
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        private BlockState state(BlockPos pos) {

            if (blocks.containsKey(pos)) {
                return blocks.get(pos);
            }

            if (pos.getY() <= 64 && (!cliff || pos.getX() < 0)) {
                return Blocks.SNOW_BLOCK.defaultBlockState();
            }

            return Blocks.AIR.defaultBlockState();
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getHeight" -> 65;
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> loaded;
                case "getBiome" -> biome;
                case "getBlockState" -> {
                    if (!loaded) {
                        throw new AssertionError("Unloaded block read");
                    }

                    yield state((BlockPos) args[0]);
                }
                case "setBlock" -> {
                    blocks.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                    yield true;
                }
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }
    }
}
