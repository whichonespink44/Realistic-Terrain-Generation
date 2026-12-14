package com.whichonespink.rtg;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.decoration.recipe.BiomeRecipe;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;
import com.whichonespink.rtg.decoration.recipe.RecipeRegistry;
import com.whichonespink.rtg.generation.GenerationIdentity;
import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Checks decoration recipe registration and lookup at the runtime boundary.
 *
 * <p>Controlled registry lookups cover recognised RTG generators, missing recipes and unkeyed noise settings.
 * Read counts check that bypassed generators and missing entries don't trigger extra lookups.
 */
public final class RecipeRegistryTest {

    @GameTest
    public void lookup(GameTestHelper test) {

        var registries = test.getLevel().registryAccess();
        var biomes = registries.lookupOrThrow(Registries.BIOME);
        var fallback = new FixedBiomeSource(biomes.getOrThrow(Biomes.PLAINS));
        var settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS);
        var configured = registries.lookupOrThrow(Registries.CONFIGURED_FEATURE);
        var recipeHolder = configured.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,
            Identifier.parse("rtg:baseline_v1/decoration_recipe")));
        var wrongHolder = configured.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,
            Identifier.parse("minecraft:ore_dirt")));
        test.assertTrue(recipeHolder.value().config() instanceof RecipeBook, "Recipe feature decodes the recipe codec");
        test.assertTrue(recipeHolder.value().feature() == BuiltInRegistries.FEATURE.getValue(
            Identifier.parse("rtg:decoration_recipe")), "The saved feature type retains its registered identity");
        var world = new LookupWorld();
        var vanilla = new NoiseBasedChunkGenerator(fallback, settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD));
        test.assertTrue(RecipeRegistry.book(world.level, vanilla).biomes().isEmpty() && world.reads.isEmpty(),
            "Non-RTG generators do not access the recipe registry");
        test.assertTrue(!GenerationIdentity.rtg(vanilla), "Vanilla noise generators are not RTG");
        test.assertTrue(!GenerationIdentity.rtg(test.getLevel().getChunkSource().getGenerator()),
            "The test world generator is not RTG");
        var unkeyed = new NoiseBasedChunkGenerator(fallback,
            Holder.direct(settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value()));
        test.assertTrue(RecipeRegistry.book(world.level, unkeyed).biomes().isEmpty() && world.reads.isEmpty(),
            "An unkeyed noise settings holder is not recognised as RTG");

        test.assertTrue(!GenerationIdentity.rtg(unkeyed), "Unkeyed noise generators are not RTG");

        for (String identity : List.of("rtg:terrain", "rtg:baseline_v1/terrain")) {
            var holder = settings.getOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(identity)));
            var source = new RtgBiomeSource(fallback, holder, biomes);
            var generator = new NoiseBasedChunkGenerator(source, holder);
            test.assertTrue(GenerationIdentity.rtg(generator), "Recognised RTG generator: " + identity);
            String key = "rtg:decoration_recipe";
            if (identity.contains("baseline_v1")) {
                key = "rtg:baseline_v1/decoration_recipe";
            }

            List<String> expectedReads = List.of("registryAccess", "lookupOrThrow", key);
            world.result = Optional.of(recipeHolder);
            world.reads.clear();
            test.assertTrue(RecipeRegistry.book(world.level, generator) == recipeHolder.value().config(),
                "Registry lookup returns the existing recipe book for " + identity);
            test.assertTrue(world.reads.equals(expectedReads), "Exact registry lookup path for " + identity);
            world.result = Optional.empty();
            world.reads.clear();
            test.assertTrue(RecipeRegistry.book(world.level, generator).biomes().isEmpty(), "Missing entry is empty");
            test.assertTrue(world.reads.equals(expectedReads), "Missing entries do not trigger another lookup");
            world.result = Optional.of(wrongHolder);
            world.reads.clear();
            test.assertTrue(RecipeRegistry.book(world.level, generator).biomes().isEmpty(), "Wrong config type is empty");
            test.assertTrue(world.reads.equals(expectedReads), "Wrong config types do not trigger another lookup");

            var bound = new RecipeBook(1, Map.of("minecraft:plains", BiomeRecipe.empty()));
            ((RtgBiomeSource) generator.getBiomeSource()).bindAuthoring(
                GenerationSettings.completePreset().withDecorations(bound));
            world.reads.clear();
            test.assertTrue(RecipeRegistry.book(world.level, generator) == bound && world.reads.isEmpty(),
                "Bound world settings take precedence without reading the registry");
        }

        test.succeed();
    }

    private static final class LookupWorld implements InvocationHandler {

        private final List<String> reads = new ArrayList<>();
        private Optional<?> result = Optional.empty();
        private final Registry<?> registry;
        private final RegistryAccess access;
        private final WorldGenLevel level;

        private LookupWorld() {

            registry = proxy(Registry.class);
            access = proxy(RegistryAccess.class);
            level = proxy(WorldGenLevel.class);
        }

        private <T> T proxy(Class<T> type) {

            return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, this));
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {

            switch (method.getName()) {
                case "registryAccess":
                    reads.add("registryAccess");
                    return access;
                case "lookupOrThrow":
                    if (!Registries.CONFIGURED_FEATURE.equals(arguments[0])) {
                        throw new AssertionError("Unexpected registry: " + arguments[0]);
                    }

                    reads.add("lookupOrThrow");
                    return registry;
                case "get":
                    reads.add(((ResourceKey<?>) arguments[0]).identifier().toString());
                    return result;
                default:
                    throw new AssertionError("Unexpected lookup access: " + method.getName());
            }
        }
    }
}
