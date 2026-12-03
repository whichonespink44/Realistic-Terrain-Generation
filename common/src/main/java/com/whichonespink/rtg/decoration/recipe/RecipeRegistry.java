package com.whichonespink.rtg.decoration.recipe;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.RtgBiomeSource;
import com.whichonespink.rtg.generation.GenerationIdentity;

/**
 * Registers the recipe data carrier and resolves a generator's decoration book.
 *
 * <p>The registered feature stores RecipeBook through its codec but doesn't place blocks itself.
 * DecorationEngine executes the brushes during the decoration pass.
 *
 * <p>Non-RTG generators receive an empty book. An RTG biome source's resolved authoring data takes
 * precedence over the configured-feature lookup, which uses the generator's resource identity.
 */
public final class RecipeRegistry {

    public static final ResourceKey<ConfiguredFeature<?, ?>> KEY = ResourceKey.create(Registries.CONFIGURED_FEATURE,
        Rtg.id("decoration_recipe"));

    public static void register() {

        Registry.register(BuiltInRegistries.FEATURE, Rtg.id("decoration_recipe"),
            new Feature<RecipeBook>(RecipeBook.CODEC) {
                public boolean place(FeaturePlaceContext<RecipeBook> c) {

                    return false;
                }
            });
    }

    public static RecipeBook book(WorldGenLevel world, ChunkGenerator generator) {

        if (!GenerationIdentity.rtg(generator)) {
            return RecipeBook.empty();
        }

        if (generator.getBiomeSource() instanceof RtgBiomeSource source
            && source.authoring() != null) {
            return source.authoring().decorations();
        }

        return world.registryAccess().lookupOrThrow(Registries.CONFIGURED_FEATURE).get(
            GenerationIdentity.key(generator, KEY)).map(
            h -> h.value().config() instanceof RecipeBook recipes ? recipes : RecipeBook.empty()).orElse(
            RecipeBook.empty());
    }

}
