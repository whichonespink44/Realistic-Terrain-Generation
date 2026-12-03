package com.whichonespink.rtg;

import com.whichonespink.rtg.config.GenerationPolicies;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.PatchBrushes;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.brush.settings.PlacementFilter;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter.BankSite;

/**
 * Checks brush target selection and placement filters against controlled biome and block queries.
 *
 * <p>Covers anchor and footprint checks, neighbouring columns and bank sites, including calls without an active
 * decoration frame or brush. The fixtures isolate eligibility from the decoration's own geometry.
 */
public final class BrushPlacementRulesTest {

    private static final String BIOME = "minecraft:plains";
    private static final BlockPos ANCHOR = new BlockPos(-17, 80, 31);

    @GameTest
    public void targeting(GameTestHelper test) {

        var previous = ChunkDecorationContext.CURRENT.get();
        var world = new TrackingWorld(test);
        var frame = new ChunkDecorationContext(RecipeBook.empty(), world.level, ANCHOR,
            GenerationPolicies.directorsCut());
        Brush brush = PatchBrushes.create("rtg:ground_cover");
        try {
            ChunkDecorationContext.CURRENT.remove();
            check(test, world, ANCHOR, true, true, "No active frame uses the actual biome");
            world.plains = false;
            check(test, world, ANCHOR, false, false, "No active frame cannot borrow a bank biome");
            ChunkDecorationContext.CURRENT.set(frame);
            bank(frame, ANCHOR, BIOME);
            check(test, world, ANCHOR, false, false, "A bank without an active brush is ignored");
            frame.brush = brush;
            check(test, world, ANCHOR, false, false, "Normal targets do not borrow bank biomes");

            frame.brush = brush.target(BrushTarget.BANKS);
            check(test, world, ANCHOR, true, true, "Bank biome can differ from the sampled biome");
            check(test, world, ANCHOR.above(), false, true, "Footprints may extend above the bank anchor");
            check(test, world, ANCHOR.east(), false, false, "A neighbouring column needs its own bank site");
            bank(frame, ANCHOR, "minecraft:desert");
            check(test, world, ANCHOR, false, false, "Recorded bank biome must match");
            world.plains = true;
            check(test, world, ANCHOR, false, true, "An actual biome match only bypasses footprint bank checks");
            frame.banks = Map.of();
            check(test, world, ANCHOR, false, true, "Bank anchors need a recorded site even in the actual biome");

            bank(frame, ANCHOR, BIOME);
            world.plains = false;
            BlockState[] ground = {Blocks.GRASS_BLOCK.defaultBlockState(), Blocks.MOSS_BLOCK.defaultBlockState(),
                Blocks.PALE_MOSS_BLOCK.defaultBlockState(), Blocks.SAND.defaultBlockState(),
                Blocks.RED_SAND.defaultBlockState(), Blocks.STONE.defaultBlockState()};
            for (BrushTarget target : List.of(BrushTarget.BANKS, BrushTarget.LUSH_BANKS, BrushTarget.SANDY_BANKS)) {
                frame.brush = brush.target(target);
                for (int i = 0; i < ground.length; i++) {
                    world.ground = ground[i];
                    boolean allowed = target == BrushTarget.BANKS
                        || target == BrushTarget.LUSH_BANKS && i < 3
                        || target == BrushTarget.SANDY_BANKS && (i == 3 || i == 4);
                    check(test, world, ANCHOR, allowed, true, "Substrate rule for " + target + " / " + i);
                }
            }

            world.ground = Blocks.STONE.defaultBlockState();
            frame.brush = brush.target(BrushTarget.BANKS).filters(new PlacementFilter(81, 90, -1, List.of()));
            check(test, world, ANCHOR, false, true, "Height filters apply to anchors, not footprints");
            frame.brush = brush.target(BrushTarget.BANKS)
                .filters(new PlacementFilter(-2048, 2048, -1, List.of("minecraft:sand")));
            check(test, world, ANCHOR, false, true, "Ground filters apply before bank acceptance");
            world.plains = true;
            frame.brush = brush.filters(new PlacementFilter(81, 90, -1, List.of()));
            check(test, world, ANCHOR, false, true, "Normal biome anchors also obey placement filters");
            frame.brush = brush;
            world.loaded = false;
            check(test, world, ANCHOR, false, false, "Unavailable chunks reject both checks");
            world.loaded = true;
            check(test, world, new BlockPos(-17, -65, 31), false, false, "Below-world positions are rejected");
            check(test, world, new BlockPos(-17, 320, 31), false, false, "Upper world limit is exclusive");
            check(test, world, new BlockPos(-17, -64, 31), false, true,
                "Lowest footprint position is valid but its anchor support is outside the world");

            frame.brush = brush.target(BrushTarget.LUSH_BANKS);
            world.plains = false;
            world.ground = Blocks.GRASS_BLOCK.defaultBlockState();
            world.reads.clear();
            test.assertTrue(BrushPlacementRules.placement(world.level, ANCHOR, BIOME), "Valid lush bank anchor");
            test.assertTrue(world.reads.equals(List.of("getMinY", "getMaxY", "hasChunk:-2,1",
                "getBlockState:-17, 79, 31")), "Anchor filters precede substrate reads without sampling the biome");
            world.reads.clear();
            test.assertTrue(BrushPlacementRules.sameBiome(world.level, ANCHOR.above(), BIOME), "Valid bank footprint");
            test.assertTrue(world.reads.equals(List.of("getMinY", "getMaxY", "hasChunk:-2,1",
                "getBiome:-17, 81, 31")), "Footprints check safe access and the actual biome without reading ground");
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

    private static void bank(ChunkDecorationContext frame, BlockPos position, String biome) {

        long column = ((long) position.getX() << 32) ^ (position.getZ() & 0xffffffffL);
        frame.banks = Map.of(column, new BankSite(position, biome));
    }

    private static void check(GameTestHelper test, TrackingWorld world, BlockPos position,
                              boolean anchor, boolean footprint, String message) {

        test.assertTrue(BrushPlacementRules.placement(world.level, position, BIOME) == anchor, message + " (anchor)");
        test.assertTrue(BrushPlacementRules.sameBiome(world.level, position, BIOME) == footprint,
            message + " (footprint)");
    }

    static final class TrackingWorld implements InvocationHandler {

        final WorldGenLevel level;
        final List<String> reads = new ArrayList<>();
        final Holder<Biome> plainsBiome;
        final Holder<Biome> desertBiome;
        boolean plains = true;
        boolean loaded = true;
        BlockState ground = Blocks.GRASS_BLOCK.defaultBlockState();

        TrackingWorld(GameTestHelper test) {

            var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
            plainsBiome = registry.getOrThrow(Biomes.PLAINS);
            desertBiome = registry.getOrThrow(Biomes.DESERT);
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            String name = method.getName();
            switch (name) {
                case "getMinY":
                    reads.add(name);
                    return -64;
                case "getMaxY":
                    reads.add(name);
                    return 320;
                case "hasChunk":
                    reads.add(name + ":" + arguments[0] + "," + arguments[1]);
                    return loaded;
                case "getBiome":
                    reads.add(name + ":" + ((BlockPos) arguments[0]).toShortString());
                    return plains ? plainsBiome : desertBiome;
                case "getBlockState":
                    reads.add(name + ":" + ((BlockPos) arguments[0]).toShortString());
                    return ground;
                default:
                    throw new AssertionError("Unexpected world access: " + name);
            }
        }
    }
}
