package com.whichonespink.rtg.surface.water;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks terracotta bank painting through the full column discovery and decoration-site path.
 */
public final class BadlandsBankTest {

    @GameTest
    public void terracottaBanks(GameTestHelper test) {

        for (String biome : List.of("minecraft:badlands", "minecraft:eroded_badlands", "minecraft:wooded_badlands")) {
            var fixture = new Bank(test, biome);
            var palette = WaterSurfaces.Treatment.lushBank().material(0, "minecraft:grass_block");
            var settings = WaterSurfaces.defaults().override(biome, palette);
            var sites = fixture.paint(settings);
            test.assertTrue(fixture.state(new BlockPos(0, 63, 4)).is(Blocks.GRASS_BLOCK),
                "Terracotta low banks accept the authored lush treatment in " + biome);
            test.assertTrue(fixture.state(new BlockPos(1, 63, 4)).is(Blocks.GRASS_BLOCK),
                "Coloured terracotta strata also accept bank painting");
            test.assertTrue(fixture.state(new BlockPos(0, 63, 5)).is(
                    BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:white_glazed_terracotta"))),
                "Glazed terracotta is not natural bank substrate");
            test.assertTrue(fixture.state(new BlockPos(0, 63, 6)).is(Blocks.DIAMOND_ORE),
                "Ores remain protected");
            test.assertTrue(sites.contains(new WaterSurfacePainter.BankSite(new BlockPos(0, 64, 4), biome)),
                "Painted bank becomes a decoration site");
            test.assertTrue(fixture.state(new BlockPos(0, 66, 0)).is(Blocks.TERRACOTTA),
                "Faces above the configured bank height retain terracotta");
            test.assertTrue(fixture.state(new BlockPos(12, 63, 4)).is(Blocks.TERRACOTTA),
                "Distant mesa terrain remains unchanged");
            test.assertTrue(fixture.state(new BlockPos(0, 62, 4)).is(Blocks.TERRACOTTA),
                "Painting respects the one-block authored depth");
            var preserved = new Bank(test, biome);
            test.assertTrue(preserved.paint(settings.mode(biome, false, WaterSurfaces.Mode.PRESERVE)).isEmpty(),
                "Explicit bank preservation still wins");
        }

        test.succeed();
    }

    private static final class Bank implements InvocationHandler {

        private final GameTestHelper test;
        private final String biome;
        private final Map<BlockPos, BlockState> writes = new HashMap<>();

        private Bank(GameTestHelper test, String biome) {

            this.test = test;
            this.biome = biome;
        }

        private List<WaterSurfacePainter.BankSite> paint(WaterSurfaces settings) {

            var world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
            return WaterSurfacePainter.paint(world, BlockPos.ZERO, settings, Bank::inland);
        }

        private static boolean inland(Integer x, Integer z) {

            return true;
        }

        private static int top(int x, int z) {

            if (x < 0) {
                return 59;
            }

            return z == 0 ? 66 : 63;
        }

        private BlockState state(BlockPos position) {

            BlockState written = writes.get(position);
            if (written != null) {
                return written;
            }

            int x = position.getX();
            int y = position.getY();
            if (x == 0 && y == 63 && position.getZ() == 5) {
                return BuiltInRegistries.BLOCK.getValue(
                    Identifier.parse("minecraft:white_glazed_terracotta")).defaultBlockState();
            }

            if (x == 0 && y == 63 && position.getZ() == 6) {
                return Blocks.DIAMOND_ORE.defaultBlockState();
            }

            if (y <= top(x, position.getZ())) {
                if (x == 1) {
                    return BuiltInRegistries.BLOCK.getValue(
                        Identifier.parse("minecraft:orange_terracotta")).defaultBlockState();
                }

                return Blocks.TERRACOTTA.defaultBlockState();
            }

            if (x < 0 && y <= 62) {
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
                case "hasChunk" -> true;
                case "getSeed" -> 1234L;
                case "getLevel" -> test.getLevel();
                case "registryAccess" -> test.getLevel().registryAccess();
                case "getBiome" -> test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME)
                    .getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(biome)));
                case "getHeight" -> top((int) args[1], (int) args[2]) + 1;
                case "getBlockState" -> state((BlockPos) args[0]);
                case "setBlock" -> write((BlockPos) args[0], (BlockState) args[1]);
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }

        private boolean write(BlockPos position, BlockState state) {

            test.assertTrue(position.getX() >= 0 && position.getX() < 16
                    && position.getZ() >= 0 && position.getZ() < 16,
                "Writes stay inside the central chunk");
            writes.put(position.immutable(), state);
            return true;
        }
    }
}
