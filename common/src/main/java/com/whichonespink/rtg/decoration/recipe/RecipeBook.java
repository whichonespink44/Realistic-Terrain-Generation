package com.whichonespink.rtg.decoration.recipe;

import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Stores the versioned collection of biome decoration recipes used during generation.
 *
 * <p>The codec carries this data as a feature configuration, independently of the authoring UI.
 * Construction validates the schema version and biome identifiers, then copies the map. Missing biomes
 * share an empty recipe that leaves native features allowed and adds no brushes.
 *
 * <p>The with method returns a new book. RecipeRegistry selects the book for the current generator.
 */
public record RecipeBook(int version, Map<String, BiomeRecipe> biomes) implements FeatureConfiguration {

    public static final Gson GSON = new Gson();
    public static final Codec<RecipeBook> CODEC = Codec.PASSTHROUGH.xmap(
        d -> GSON.fromJson(d.convert(JsonOps.INSTANCE).getValue(), RecipeBook.class),
        recipes -> new Dynamic<>(JsonOps.INSTANCE, GSON.toJsonTree(recipes)));

    public RecipeBook {

        if (version != 1 && version != 2) {
            throw new IllegalArgumentException("Unsupported decoration schema: " + version);
        }

        biomes = biomes == null ? Map.of() : Map.copyOf(biomes);
        for (var id : biomes.keySet()) {
            Identifier.parse(id);
            if (version == 1 && biomes.get(id).hasExplicitVariants()) {
                throw new IllegalArgumentException("Explicit decoration variants require schema 2");
            }
        }
    }

    public static RecipeBook empty() {

        return new RecipeBook(1, Map.of());
    }

    // Missing biomes share an immutable default instead of allocating on every lookup.
    private static final BiomeRecipe EMPTY_RECIPE = BiomeRecipe.empty();

    public BiomeRecipe recipe(String biome) {

        return biomes.getOrDefault(biome, EMPTY_RECIPE);
    }

    public RecipeBook with(String biome, BiomeRecipe recipe) {

        var m = new TreeMap<>(biomes);
        m.put(biome, recipe);
        return new RecipeBook(recipe.hasExplicitVariants() ? 2 : version, m);
    }

}
