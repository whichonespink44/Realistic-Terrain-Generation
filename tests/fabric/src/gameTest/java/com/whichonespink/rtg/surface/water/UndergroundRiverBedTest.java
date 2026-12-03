package com.whichonespink.rtg.surface.water;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

/**
 * Checks underground bed painting against real palettes with bounded water-column fixtures.
 */
public final class UndergroundRiverBedTest {

    private static final class Column implements InvocationHandler {

        private final GameTestHelper test;
        private final String biome;
        private final Map<Integer, BlockState> blocks = new HashMap<>();
        private int writes;

        private Column(GameTestHelper test, String biome) {

            this.test = test;
            this.biome = biome;
            for (int y = 50; y <= 59; y++) {
                blocks.put(y, Blocks.STONE.defaultBlockState());
            }

            for (int y = 60; y <= 62; y++) {
                blocks.put(y, Blocks.WATER.defaultBlockState());
            }

            blocks.put(78, Blocks.STONE.defaultBlockState());
            blocks.put(110, Blocks.GRASS_BLOCK.defaultBlockState());
        }

        private void paint(WaterSurfaces settings) {

            var world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
            WaterSurfacePainter.paintUndergroundBed(world, -16, 32, 63, settings, new HashMap<>());
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {

            return switch (method.getName()) {
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> true;
                case "getSeed" -> 1234L;
                case "registryAccess" -> test.getLevel().registryAccess();
                case "getBiome" -> test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME)
                    .getOrThrow(ResourceKey.create(Registries.BIOME, Identifier.parse(biome)));
                case "getBlockState" ->
                    blocks.getOrDefault(((BlockPos) args[0]).getY(), Blocks.AIR.defaultBlockState());
                case "setBlock" -> write((BlockPos) args[0], (BlockState) args[1]);
                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }

        private boolean write(BlockPos pos, BlockState state) {

            test.assertTrue(pos.getX() == -16 && pos.getZ() == 32, "Painting remains in the selected column");
            blocks.put(pos.getY(), state);
            writes++;
            return true;
        }
    }

    private static WaterSurfaces.Treatment palette(String material) {

        return new WaterSurfaces.Treatment(true, List.of(material), List.of(100), 16, 1, 2, 3, 2);
    }

    @GameTest
    public void bedSettings(GameTestHelper test) {

        var settings = WaterSurfaces.defaults().beds(palette("minecraft:clay"))
            .bedOverride("minecraft:frozen_river", palette("minecraft:andesite"));
        for (String biome : List.of("minecraft:river", "minecraft:frozen_river")) {
            var column = new Column(test, biome);
            column.paint(settings);
            var expected = biome.equals("minecraft:river") ? Blocks.CLAY : Blocks.ANDESITE;
            test.assertTrue(column.writes == 2 && column.blocks.get(59).is(expected)
                && column.blocks.get(58).is(expected), "Global or biome-specific treatment paints the configured bed depth");
            test.assertTrue(column.blocks.get(57).is(Blocks.STONE) && column.blocks.get(62).is(Blocks.WATER)
                    && column.blocks.get(78).is(Blocks.STONE) && column.blocks.get(110).is(Blocks.GRASS_BLOCK),
                "Water, deeper terrain, ceiling and mountain surface are untouched");
            var preserved = new Column(test, biome);
            preserved.paint(settings.mode(biome, true, WaterSurfaces.Mode.PRESERVE));
            test.assertTrue(preserved.writes == 0, "Preserve policy prevents underground painting");
        }

        var disabled = new Column(test, "minecraft:river");
        disabled.paint(settings.beds(settings.beds().enabled(false)));
        test.assertTrue(disabled.writes == 0, "Disabled global treatment remains disabled underground");
        test.succeed();
    }

    @GameTest
    public void bedBoundaries(GameTestHelper test) {

        var settings = WaterSurfaces.defaults().beds(palette("minecraft:clay"));
        for (int gap : new int[]{62, 60, 59}) {
            var floating = new Column(test, "minecraft:river");
            floating.blocks.put(gap, Blocks.AIR.defaultBlockState());
            floating.paint(settings);
            test.assertTrue(floating.writes == 0, "An air gap prevents painting a separate cave floor");
        }

        var deep = new Column(test, "minecraft:river");
        for (int y = 54; y <= 62; y++) {
            deep.blocks.put(y, Blocks.WATER.defaultBlockState());
        }

        deep.paint(settings);
        test.assertTrue(deep.writes == 0, "Flooded caves deeper than the passage bound are skipped");
        var ore = new Column(test, "minecraft:river");
        ore.blocks.put(59, Blocks.DIAMOND_ORE.defaultBlockState());
        ore.paint(settings);
        test.assertTrue(ore.writes == 0, "Non-replaceable beds remain intact");
        var land = new Column(test, "minecraft:plains");
        land.paint(settings);
        test.assertTrue(land.writes == 0, "Non-river underground water is not painted");
        var unsupported = new Column(test, "minecraft:river");
        unsupported.blocks.put(58, Blocks.AIR.defaultBlockState());
        unsupported.paint(settings.beds(palette("minecraft:gravel")));
        test.assertTrue(unsupported.writes == 0, "Falling materials require support");
        test.succeed();
    }
}
