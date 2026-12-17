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
import net.minecraft.world.level.levelgen.Heightmap;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.surface.BiomeSurfaceSettings;
import com.whichonespink.rtg.surface.SurfaceBook;
import com.whichonespink.rtg.surface.TerrestrialSurface;
import com.whichonespink.rtg.surface.TerrestrialSurface.Underwater;
import com.whichonespink.rtg.surface.UnderwaterSurface;

public final class UnderwaterSurfaceTest {

    private static final String FOREST = "minecraft:forest";
    private static final BlockPos BED = new BlockPos(0, 58, 0);

    @GameTest
    public void shallowBeds(GameTestHelper test) {

        var pool = new Pool(test);
        var plain = new Underwater(4, false, false, false);
        var first = new Underwater(4, false, false, true);
        var water = WaterSurfaces.defaults().beds(new WaterSurfaces.Treatment(true,
            List.of("minecraft:clay"), List.of(1), 16, 1, 1, 3, 2));
        pool.paint(water, Underwater.OFF, false);
        test.assertTrue(pool.writes.isEmpty(), "Zero reach leaves the seabed alone");
        pool.paint(water, new Underwater(3, false, false, false), false);
        test.assertTrue(pool.writes.isEmpty(), "Four water blocks exceed reach three");
        pool.paint(water, plain, false);
        test.assertTrue(pool.state(BED).is(Blocks.GRAVEL) && pool.state(BED.below()).is(Blocks.STONE),
            "Only the base reaches the fourth water block by default");
        pool.paint(water, new Underwater(4, true, true, false), false);
        test.assertTrue(pool.state(BED).is(Blocks.COBBLESTONE) && pool.state(BED.below()).is(Blocks.ANDESITE)
            && pool.state(BED.below(2)).is(Blocks.DIAMOND_ORE), "Optional mixes and filler preserve ore");
        pool.paint(water, plain, true);
        test.assertTrue(pool.state(BED).is(Blocks.CLAY), "Inland beds have first refusal");
        pool.paint(water, first, true);
        test.assertTrue(pool.state(BED).is(Blocks.GRAVEL), "Terrestrial priority wins automatic inland beds");
        pool.paint(water.mode(FOREST, true, WaterSurfaces.Mode.PRESERVE), first, true);
        test.assertTrue(pool.writes.isEmpty(), "Explicit preservation wins");
        pool.paint(water.mode(FOREST, true, WaterSurfaces.Mode.PAINT), first, true);
        test.assertTrue(pool.state(BED).is(Blocks.CLAY), "Explicit painting wins");
        var gaps = water.beds(new WaterSurfaces.Treatment(true, List.of("minecraft:clay"), List.of(1),
            16, 0, 1, 3, 2));
        pool.paint(gaps, plain, true);
        test.assertTrue(pool.state(BED).is(Blocks.GRAVEL), "Unpainted inland gaps fall back to the surface");
        pool.depth = -1;
        pool.paint(water, new Underwater(4, false, true, false), false);
        test.assertTrue(pool.state(BED).is(Blocks.GRAVEL) && pool.state(BED.below(2)).is(Blocks.DIAMOND_ORE),
            "Native filler depth respects protected blocks");
        pool.biome = "minecraft:swamp";
        pool.paint(water, first, true);
        test.assertTrue(pool.writes.isEmpty(), "Automatic treatment respects preserved bed tags");
        pool.biome = "minecraft:ocean";
        pool.paint(water, first, false);
        test.assertTrue(pool.writes.isEmpty(), "Ocean beds stay independent");
        test.succeed();
    }

    private static final class Pool implements InvocationHandler {

        private final GameTestHelper test;
        private final Map<BlockPos, BlockState> writes = new HashMap<>();
        private String biome = FOREST;
        private boolean inland;
        private int depth = 2;

        private Pool(GameTestHelper test) {

            this.test = test;
        }

        private void paint(WaterSurfaces water, Underwater settings, boolean inland) {

            writes.clear();
            this.inland = inland;
            var world = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
            var treatment = new TerrestrialSurface(TerrestrialSurface.Mode.REPLACE, null, null, false, settings);
            var rule = new SurfaceBook.Rule("wet", true, "minecraft:cobblestone", List.of("minecraft:gravel"),
                12, 8, 0, 1, 1, SurfaceBook.Selection.BELOW);
            var book = SurfaceBook.empty().base(biome, new SurfaceBook.Base("minecraft:gravel", "minecraft:andesite", depth))
                .features(biome, new BiomeSurfaceSettings(null, null, treatment)).with(biome, List.of(rule));
            WaterSurfacePainter.paint(world, BlockPos.ZERO, water, this::inland, false,
                UnderwaterSurface.create(world, book));
        }

        private boolean inland(Integer x, Integer z) {

            return inland;
        }

        private BlockState state(BlockPos position) {

            var written = writes.get(position);
            if (written != null) {
                return written;
            }

            int y = position.getY();
            if (y <= 58) {
                return (y == 56 ? Blocks.DIAMOND_ORE : Blocks.STONE).defaultBlockState();
            }

            return (y <= 62 ? Blocks.WATER : Blocks.AIR).defaultBlockState();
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
                case "getHeight" -> args[0] == Heightmap.Types.OCEAN_FLOOR_WG ? 59 : 63;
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
