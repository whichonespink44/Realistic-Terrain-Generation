package com.whichonespink.rtg;

import com.whichonespink.rtg.config.GenerationPolicies;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

import com.google.gson.JsonObject;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.brush.BrushExecutor;
import com.whichonespink.rtg.decoration.brush.BrushRegistry;
import com.whichonespink.rtg.decoration.brush.helper.BrushPlacementRules;
import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.BrushTarget;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.surface.water.WaterSurfacePainter.BankSite;

/**
 * Checks brush execution results and the active brush context used during placement.
 *
 * <p>Controlled fixtures cover successful and failed attempts, disabled and unknown brushes, and bank placement
 * without relying on a naturally generated biome's decoration distribution.
 */
public final class BrushExecutorTest {

    private static final String TYPE = "rtg-test:brush-execution";
    private static final String BIOME = "minecraft:plains";
    private static final BlockPos ORIGIN = new BlockPos(-32, 80, 16);

    interface Execution {

        void run(ChunkDecorationContext frame, String biome, Brush brush, List<BankSite> sites);
    }

    static void register() {

        if (BrushRegistry.get(TYPE) == null) {
            BrushRegistry.register(TYPE, BrushExecutorTest::place);
        }
    }

    private static boolean place(WorldGenLevel level, BlockPos position, String biome, Brush brush, Random random) {

        var world = (RecordingWorld) Proxy.getInvocationHandler(level);
        world.trace.add("place:" + position + ":" + biome + ":" + random.nextLong());
        if (ChunkDecorationContext.CURRENT.get().brush != brush) {
            throw new AssertionError("The executing brush must be active during placement");
        }

        if (world.failPlacement) {
            throw new IllegalStateException("Placement failure");
        }

        return false;
    }

    @GameTest
    public void execution(GameTestHelper test) {

        register();
        var brush = brush(BrushTarget.BIOME, 4, 0, true, TYPE);
        var normal = trace(test, brush, 42, true, true, 0, false, BrushExecutor::execute);
        test.assertTrue(placements(normal) == 4
                && normal.contains("active:null"),
            "Integral attempts invoke the placer even when it returns false");
        var failed = trace(test, brush, 42, true, true, 0, true, BrushExecutor::execute);
        test.assertTrue(placements(failed) == 1
                && failed.contains("failure:java.lang.IllegalStateException:Placement failure")
                && failed.contains("active:null"),
            "Placement failure propagates and stops further attempts");
        var disabled = trace(test, brush(BrushTarget.BIOME, 4, 0, false, TYPE),
            42, true, true, 0, false, BrushExecutor::execute);
        test.assertTrue(disabled.equals(List.of("active:sentinel")), "Disabled brushes leave context untouched");
        var missing = trace(test, brush(BrushTarget.BIOME, 4, 0, true, "rtg-test:missing"),
            42, true, true, 0, false, BrushExecutor::execute);
        test.assertTrue(missing.equals(disabled), "Unknown brushes leave context untouched");
        var bank = trace(test, brush(BrushTarget.BANKS, 4, 0, true, TYPE),
            42, false, true, 0, false, BrushExecutor::execute);
        test.assertTrue(placements(bank) == 4,
            "Bank candidates retain their recorded biome and the phase-captured site list");
        test.succeed();
    }

    private static int placements(List<String> trace) {

        int count = 0;
        for (String event : trace) {
            if (event.startsWith("place:")) {
                count++;
            }
        }

        return count;
    }

    static Brush brush(BrushTarget target, double attempts, double strength, boolean enabled, String type) {

        return new Brush("execution", "Execution", type, enabled,
            new BrushDistribution(attempts, 64, strength, target), new JsonObject());
    }

    static List<String> trace(GameTestHelper test, Brush brush, long seed, boolean plains, boolean loaded,
                              int ground, boolean failPlacement, Execution execution) {

        var world = new RecordingWorld(test, seed, failPlacement);
        world.delegate.plains = plains;
        world.delegate.loaded = loaded;
        world.delegate.ground = switch (ground) {
            case 1 -> Blocks.SAND.defaultBlockState();
            case 2 -> Blocks.STONE.defaultBlockState();
            default -> Blocks.GRASS_BLOCK.defaultBlockState();
        };
        var frame = new ChunkDecorationContext(RecipeBook.empty(), world.level, ORIGIN,
            GenerationPolicies.directorsCut());
        var sentinel = brush(BrushTarget.BIOME, 0, 0, false, TYPE);
        frame.brush = sentinel;
        List<BankSite> sites = List.of(new BankSite(ORIGIN.east(3), BIOME),
            new BankSite(ORIGIN.east(5), "minecraft:desert"), new BankSite(ORIGIN.east(1), BIOME));
        var banks = new HashMap<Long, BankSite>();
        for (var site : sites) {
            banks.put(BrushPlacementRules.columnKey(site.pos()), site);
        }

        frame.banks = banks;

        // The phase's captured list must survive later replacement of the frame field.
        frame.sites = List.of();
        var previous = ChunkDecorationContext.CURRENT.get();
        ChunkDecorationContext.CURRENT.set(frame);
        try {
            try {
                String biome = BIOME;
                if (brush.type().equals("rtg:icebergs")) {
                    biome = "minecraft:frozen_ocean";
                }

                execution.run(frame, biome, brush, sites);
            }
            catch (RuntimeException | Error exception) {
                if (exception instanceof Error && !"Callback error".equals(exception.getMessage())) {
                    throw exception;
                }

                world.trace.add("failure:" + exception.getClass().getName() + ":" + exception.getMessage());
            }

            if (frame.brush == sentinel) {
                world.trace.add("active:sentinel");
            }
            else if (frame.brush == null) {
                world.trace.add("active:null");
            }
            else {
                throw new AssertionError("Brush context leaked after execution");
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

        return world.trace;
    }

    private static final class RecordingWorld implements InvocationHandler {

        private final BrushPlacementRulesTest.TrackingWorld delegate;
        private final List<String> trace = new ArrayList<>();
        private final WorldGenLevel level;
        private final long seed;
        private final boolean failPlacement;

        private RecordingWorld(GameTestHelper test, long seed, boolean failPlacement) {

            delegate = new BrushPlacementRulesTest.TrackingWorld(test);
            this.seed = seed;
            this.failPlacement = failPlacement;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            String name = method.getName();
            switch (name) {
                case "getSeed":
                    trace.add("seed:" + seed);
                    return seed;
                case "getHeight":
                    trace.add("height:" + arguments[0] + ":" + arguments[1] + ":" + arguments[2]);
                    return 80;
                case "setBlock":
                    trace.add("write:" + arguments[0] + ":" + arguments[1] + ":" + arguments[2]);
                    return true;
                case "getLevel":
                    trace.add("getLevel:" + (ChunkDecorationContext.CURRENT.get().brush == null));
                    throw new IllegalStateException("Stop at generator access");
                default:
                    delegate.reads.clear();
                    Object result = delegate.invoke(proxy, method, arguments);
                    trace.addAll(delegate.reads);
                    return result;
            }
        }
    }
}
