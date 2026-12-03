package com.whichonespink.rtg.biome.colour;

import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Stores per-biome grass variation settings in a serializable configured-feature payload.
 *
 * <p>The feature registration in GrassColourRuntime carries this data without placing blocks. Exported
 * resources can therefore supply grass settings through the configured-feature registry. Missing biomes
 * use disabled defaults, and updates return a new book instead of changing the existing map.
 */
public record GrassColourBook(Map<String, GrassVariation> biomes) implements FeatureConfiguration {

    public static final Gson GSON = new Gson();
    public static final Codec<GrassColourBook> CODEC = Codec.PASSTHROUGH.xmap(d -> GSON.fromJson(d.convert(JsonOps.INSTANCE).getValue(), GrassColourBook.class), b -> new Dynamic<>(JsonOps.INSTANCE, GSON.toJsonTree(b)));

    public GrassColourBook {

        biomes = biomes == null ? Map.of() : Map.copyOf(biomes);
        if (biomes.size() > 1024) {
            throw new IllegalArgumentException("Too many grass palettes");
        }

        biomes.keySet().forEach(net.minecraft.resources.Identifier::parse);
    }

    public static GrassColourBook empty() {

        return new GrassColourBook(Map.of());
    }

    public GrassVariation get(String biome) {

        return biomes.getOrDefault(biome, GrassVariation.defaults());
    }

    public GrassColourBook with(String biome, GrassVariation value) {

        var copy = new TreeMap<>(biomes);
        if (value == null) {
            copy.remove(biome);
        }
        else {
            copy.put(biome, value);
        }

        return new GrassColourBook(copy);
    }
}
