package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.config.GenerationPolicies;
import com.whichonespink.rtg.decoration.ChunkDecorationContext;
import com.whichonespink.rtg.decoration.DecorationEngine;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Checks the lifetime of the active chunk decoration context and native feature identity.
 *
 * <p>Nested and throwing calls must restore the outer context, while a completed top-level call leaves no active
 * frame. Phase checks cover the state callers use to distinguish native and custom decoration work.
 */
public final class ChunkDecorationContextTest {

    private static final IllegalStateException FAILURE = new IllegalStateException("Lifecycle fixture failure");

    @GameTest
    public void lifecycle(GameTestHelper test) throws Throwable {

        var previous = ChunkDecorationContext.CURRENT.get();
        var world = new EmptyWorld(test);
        var parent = new ChunkDecorationContext(RecipeBook.empty(), world.level, BlockPos.ZERO,
            GenerationPolicies.directorsCut());
        try {
            checkGeneratorRestoration(test, world, parent);
            checkFeatureRestoration(test, world, parent);
            checkPhases(test, world);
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

    private static void checkGeneratorRestoration(GameTestHelper test, EmptyWorld world,
                                                  ChunkDecorationContext parent) throws Throwable {

        var registries = test.getLevel().registryAccess();
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(
            ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse("rtg:baseline_v1/terrain")));
        var biome = registries.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var generator = new NoiseBasedChunkGenerator(new FixedBiomeSource(biome), settings);
        // This generator is created outside world startup.
        if (generator.getBiomeSource() instanceof RtgBiomeSource source) {
            source.bindGenerationPolicies(GenerationPolicies.gameplayFriendly());
        }

        Method wrapper = wrapper(ChunkGenerator.class, "rtg$recipe");
        var chunk = test.getLevel().getChunkAt(test.absolutePos(BlockPos.ZERO));
        var structures = test.getLevel().structureManager();
        Operation<Void> failing = new Operation<>() {

            @Override
            public Void call(Object... arguments) {

                var active = ChunkDecorationContext.CURRENT.get();
                test.assertTrue(active != null && active != parent && active.level == world.level,
                    "The generator installs its own chunk context");
                test.assertTrue(active.regions.biomes().containsKey("minecraft:forest"),
                    "The chunk context carries regional definitions from the configured feature");
                throw FAILURE;
            }
        };
        Operation<Void> nested = new Operation<>() {

            @Override
            public Void call(Object... arguments) {

                var outer = ChunkDecorationContext.CURRENT.get();
                expectFailure(wrapper, generator, world.level, chunk, structures, failing);
                test.assertTrue(ChunkDecorationContext.CURRENT.get() == outer,
                    "Nested generation restores the outer chunk context after failure");
                throw FAILURE;
            }
        };
        ChunkDecorationContext.CURRENT.set(parent);
        expectFailure(wrapper, generator, world.level, chunk, structures, nested);
        test.assertTrue(ChunkDecorationContext.CURRENT.get() == parent, "The parent context is restored after failure");
        ChunkDecorationContext.CURRENT.remove();
        expectFailure(wrapper, generator, world.level, chunk, structures, failing);
        test.assertTrue(ChunkDecorationContext.CURRENT.get() == null, "Top-level failure removes the chunk context");
    }

    private static void checkFeatureRestoration(GameTestHelper test, EmptyWorld world,
                                                ChunkDecorationContext parent) throws Throwable {

        var registry = test.getLevel().registryAccess().lookupOrThrow(Registries.PLACED_FEATURE);
        var firstKey = ResourceKey.create(Registries.PLACED_FEATURE, Identifier.parse("minecraft:ore_dirt"));
        var secondKey = ResourceKey.create(Registries.PLACED_FEATURE, Identifier.parse("minecraft:ore_gravel"));
        var first = registry.getOrThrow(firstKey).value();
        var second = registry.getOrThrow(secondKey).value();
        var generator = test.getLevel().getChunkSource().getGenerator();
        var random = RandomSource.create(42);
        Method wrapper = wrapper(PlacedFeature.class, "rtg$identity");
        ChunkDecorationContext.CURRENT.set(parent);
        parent.feature = "test:parent";
        Operation<Boolean> failing = new Operation<>() {

            @Override
            public Boolean call(Object... arguments) {

                test.assertTrue(secondKey.identifier().toString().equals(parent.feature),
                    "Nested feature identity is visible during placement");
                throw FAILURE;
            }
        };
        Operation<Boolean> nested = new Operation<>() {

            @Override
            public Boolean call(Object... arguments) {

                test.assertTrue(firstKey.identifier().toString().equals(parent.feature),
                    "Outer feature identity is visible during placement");
                expectFailure(wrapper, second, world.level, generator, random, BlockPos.ZERO, failing);
                test.assertTrue(firstKey.identifier().toString().equals(parent.feature),
                    "Nested feature failure restores the outer feature identity");
                return true;
            }
        };
        Object result = invoke(wrapper, first, world.level, generator, random, BlockPos.ZERO, nested);
        test.assertTrue(Boolean.TRUE.equals(result) && "test:parent".equals(parent.feature),
            "Successful feature placement restores its previous identity");
        expectFailure(wrapper, second, world.level, generator, random, BlockPos.ZERO, failing);
        test.assertTrue("test:parent".equals(parent.feature),
            "Throwing feature placement restores its previous identity");
    }

    private static void checkPhases(GameTestHelper test, EmptyWorld world) {

        var book = new RecipeBook(3, Map.of("minecraft:plains", BiomeRecipe.empty()));
        var frame = new ChunkDecorationContext(book, world.level, BlockPos.ZERO, GenerationPolicies.directorsCut());
        ChunkDecorationContext.CURRENT.set(frame);
        world.levelReads = 0;
        DecorationEngine.stage(8);
        test.assertTrue(!frame.decorated && !frame.decoratedAfter && world.levelReads == 0,
            "Earlier vanilla stages do not run RTG decoration");
        DecorationEngine.stage(9);
        int preparedReads = world.levelReads;
        test.assertTrue(frame.decorated && !frame.decoratedAfter && preparedReads > 0,
            "Stage nine prepares the surface and marks the first phase");
        DecorationEngine.stage(9);
        test.assertTrue(world.levelReads == preparedReads, "Repeated stages do not prepare the surface again");
        DecorationEngine.stage(10);
        test.assertTrue(frame.decoratedAfter && world.levelReads == preparedReads,
            "The second phase uses the already-prepared surface");
        DecorationEngine.decorate(frame);
        DecorationEngine.stage(10);
        test.assertTrue(world.levelReads == preparedReads, "Fallback completion does not rerun completed phases");

        var failed = new ChunkDecorationContext(book, world.level, BlockPos.ZERO, GenerationPolicies.directorsCut());
        ChunkDecorationContext.CURRENT.set(failed);
        world.failLevelRead = true;
        try {
            DecorationEngine.stage(9);
            throw new AssertionError("Expected surface preparation to fail");
        }
        catch (IllegalStateException exception) {
            test.assertTrue(exception == FAILURE, "Surface preparation preserves the original failure");
        }
        finally {
            world.failLevelRead = false;
        }

        int failedReads = world.levelReads;
        DecorationEngine.stage(9);
        test.assertTrue(failed.decorated && !failed.decoratedAfter && world.levelReads == failedReads,
            "The phase stays marked after a failure and is not retried");
    }

    private static Method wrapper(Class<?> type, String name) {

        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().contains(name)) {
                method.setAccessible(true);
                return method;
            }
        }

        throw new AssertionError("Missing transformed mixin wrapper: " + name);
    }

    private static Object invoke(Method method, Object target, Object... arguments) throws Throwable {

        try {
            return method.invoke(target, arguments);
        }
        catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    private static void expectFailure(Method method, Object target, Object... arguments) {

        try {
            invoke(method, target, arguments);
            throw new AssertionError("Expected lifecycle fixture failure");
        }
        catch (Throwable exception) {
            if (exception != FAILURE) {
                throw new AssertionError("Unexpected lifecycle failure", exception);
            }
        }
    }

    private static final class EmptyWorld implements InvocationHandler {

        private final GameTestHelper test;
        private final WorldGenLevel level;
        private int levelReads;
        private boolean failLevelRead;

        private EmptyWorld(GameTestHelper test) {

            this.test = test;
            level = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(),
                new Class<?>[]{WorldGenLevel.class}, this);
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            return switch (method.getName()) {
                case "registryAccess" -> test.getLevel().registryAccess();
                case "getMinY", "getHeight" -> -64;
                case "getMaxY" -> 320;
                case "hasChunk" -> false;
                case "getLevel" -> {
                    levelReads++;
                    if (failLevelRead) {
                        throw FAILURE;
                    }

                    yield test.getLevel();
                }

                default -> throw new AssertionError("Unexpected world access: " + method.getName());
            };
        }
    }
}
