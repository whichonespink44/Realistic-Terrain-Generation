package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.api.decoration.CustomDecoration;
import com.whichonespink.rtg.api.decoration.DecorationContext;
import com.whichonespink.rtg.api.decoration.DecorationRegistrar;
import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.custom.CustomDecorationExecutor;

/**
 * Checks custom decoration dispatch, callback failures and buffered block writes.
 *
 * <p>Fixture callbacks exercise accepted, rejected, empty and throwing placements, including random state and
 * write order. Runtime failures retain placement context and their cause, while Errors propagate unchanged.
 */
public final class CustomDecorationExecutionTest {

    private static final BlockPos ORIGIN = new BlockPos(8, 80, 8);
    private static final String BIOME = "minecraft:forest";
    private static final String TYPE = "rtg-test:execution";

    public static void register(DecorationRegistrar registrar) {

        registrar.register(Identifier.parse(TYPE), Codec.INT.fieldOf("mode").codec(), Fixture::new);
    }

    private static final class Fixture implements CustomDecoration {

        private final int mode;
        private final RuntimeException failure = new IllegalArgumentException("Callback failure");
        private final Error error = new AssertionError("Callback error");
        private DecorationContext context;
        private long randomValue;

        private Fixture(int mode) {

            this.mode = mode;
        }

        @Override
        public boolean place(DecorationContext context) {

            this.context = context;
            randomValue = context.random().nextLong();
            if (mode == 0) {
                return true;
            }

            context.setBlock(context.origin(), Blocks.STONE.defaultBlockState());
            context.setBlock(context.origin().above(), Blocks.GOLD_BLOCK.defaultBlockState());
            context.setBlock(context.origin(), Blocks.MOSS_BLOCK.defaultBlockState());
            if (!context.block(context.origin()).is(Blocks.MOSS_BLOCK)) {
                throw new AssertionError("Pending writes must be visible to the callback");
            }

            if (mode == 3) {
                throw failure;
            }

            if (mode == 4) {
                throw error;
            }

            return mode != 2;
        }
    }

    @GameTest
    public void lifecycle(GameTestHelper test) {

        for (int mode = 0; mode <= 4; mode++) {
            for (boolean rejectSecondWrite : List.of(false, true)) {
                var world = new RecordingWorld(rejectSecondWrite);
                var settings = new JsonObject();
                settings.addProperty("mode", mode);
                var brush = new Brush("execution-check", "Execution check", TYPE, true, settings);
                var fixture = (Fixture) brush.custom();
                var random = new Random(42);
                var expectedRandom = new Random(42);
                boolean result = false;
                Throwable failure = null;
                try {
                    result = CustomDecorationExecutor.place(world.level, ORIGIN, BIOME, brush, random);
                }
                catch (RuntimeException | Error exception) {
                    failure = exception;
                }

                test.assertTrue(fixture.randomValue == expectedRandom.nextLong()
                    && random.nextLong() == expectedRandom.nextLong(), "The callback uses the supplied random stream");
                boolean commitFailure = mode == 1 && rejectSecondWrite;
                if (mode == 3 || commitFailure) {
                    test.assertTrue(failure instanceof IllegalStateException, "Runtime failures are wrapped");
                    test.assertTrue(failure.getMessage().equals("Custom decoration " + TYPE
                        + " brush execution-check in " + BIOME + " at " + ORIGIN), "Exact failure attribution");
                    if (mode == 3) {
                        test.assertTrue(failure.getCause() == fixture.failure, "The original callback cause is retained");
                    }
                    else {
                        test.assertTrue(failure.getCause() instanceof IllegalStateException
                            && failure.getCause().getMessage().equals("Worldgen rejected custom decoration write at "
                            + ORIGIN.above()), "Commit failure identifies the rejected write");
                    }
                }
                else if (mode == 4) {
                    test.assertTrue(failure == fixture.error, "Errors propagate without runtime wrapping");
                }
                else {
                    test.assertTrue(failure == null && result == (mode == 1),
                        "Only an accepted callback with committed writes reports success");
                }

                if (mode == 1) {
                    test.assertTrue(world.attempts.equals(List.of(ORIGIN, ORIGIN.above())),
                        "Commit retains insertion order after a buffered overwrite");
                    int expectedWrites = rejectSecondWrite ? 1 : 2;
                    test.assertTrue(world.writes.size() == expectedWrites
                        && world.writes.getFirst().is(Blocks.MOSS_BLOCK), "Commit preserves existing partial-write behaviour");
                    if (!rejectSecondWrite) {
                        test.assertTrue(world.writes.get(1).is(Blocks.GOLD_BLOCK), "Second committed state is retained");
                    }
                }
                else {
                    test.assertTrue(world.attempts.isEmpty(), "Empty, rejected and throwing callbacks never commit writes");
                }

                boolean expired = false;
                try {
                    fixture.context.origin();
                }
                catch (IllegalStateException expected) {
                    expired = true;
                }

                test.assertTrue(expired, "Context closes after every callback and commit outcome");
            }
        }

        test.succeed();
    }

    private static final class RecordingWorld implements InvocationHandler {

        private final boolean rejectSecondWrite;
        private final List<BlockPos> attempts = new ArrayList<>();
        private final List<BlockState> writes = new ArrayList<>();
        private final WorldGenLevel level;

        private RecordingWorld(boolean rejectSecondWrite) {

            this.rejectSecondWrite = rejectSecondWrite;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            return switch (method.getName()) {
                case "getMinY" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> true;
                case "getBlockState" -> Blocks.AIR.defaultBlockState();
                case "setBlock" -> {
                    if (!Integer.valueOf(2).equals(arguments[2])) {
                        throw new AssertionError("Commit flags changed");
                    }

                    attempts.add(((BlockPos) arguments[0]).immutable());
                    if (rejectSecondWrite && attempts.size() == 2) {
                        yield false;
                    }

                    writes.add((BlockState) arguments[1]);
                    yield true;
                }

                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }
    }
}
