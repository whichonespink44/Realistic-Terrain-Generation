package com.whichonespink.rtg.region;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.Gson;
import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Authored order is independent of the ID order used to assign territories.
 */
public record RegionalBook(Map<String, List<RegionVariant>> biomes) implements FeatureConfiguration {

    private static final Gson GSON = new Gson();
    public static final Codec<RegionalBook> CODEC = Codec.PASSTHROUGH.xmap(RegionalBook::decode, RegionalBook::encode);
    private static final RegionalBook EMPTY = new RegionalBook(Map.of());

    public RegionalBook {

        var copy = new TreeMap<String, List<RegionVariant>>();
        for (var entry : biomes.entrySet()) {
            String biome = entry.getKey();
            Identifier.parse(biome);
            var variants = List.copyOf(entry.getValue());
            if (variants.isEmpty() || variants.size() > BiomeRegions.MAX_VARIANTS) {
                throw new IllegalArgumentException(
                    "Expected 1 to " + BiomeRegions.MAX_VARIANTS + " variants in " + biome);
            }

            var ids = new HashSet<String>();
            boolean active = false;
            for (var variant : variants) {
                if (!ids.add(variant.id())) {
                    throw new IllegalArgumentException("Duplicate variant " + variant.id() + " in " + biome);
                }

                active |= variant.weight() > 0;
            }

            if (!active) {
                throw new IllegalArgumentException("At least one variant must have positive weight in " + biome);
            }

            copy.put(biome, variants);
        }

        biomes = Map.copyOf(copy);
    }

    private static RegionalBook decode(Dynamic<?> value) {

        return GSON.fromJson(value.convert(JsonOps.INSTANCE).getValue(), RegionalBook.class);
    }

    private static Dynamic<?> encode(RegionalBook book) {

        return new Dynamic<>(JsonOps.INSTANCE, GSON.toJsonTree(book));
    }

    public static RegionalBook empty() {

        return EMPTY;
    }

    public List<RegionVariant> variants(String biome) {

        var defined = biomes.get(biome);
        if (defined != null) {
            return defined;
        }

        var key = Identifier.parse(biome);
        String path = key.getPath();
        String id = "rtg:" + path;
        if (!key.getNamespace().equals("minecraft")) {
            id = "rtg:" + key.getNamespace() + "/" + path;
        }

        StringBuilder label = new StringBuilder();
        for (String word : path.split("[_./-]+")) {
            if (word.isEmpty()) {
                continue;
            }

            if (!label.isEmpty()) {
                label.append(' ');
            }

            label.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }

        String name = label.isEmpty() ? key.getNamespace() : label.toString();
        return List.of(new RegionVariant(id, name.substring(0, Math.min(name.length(), 80)), 1));
    }

    public List<RegionVariant> eligible(String biome) {

        var enabled = new ArrayList<RegionVariant>();
        for (var variant : variants(biome)) {
            if (variant.weight() > 0) {
                enabled.add(variant);
            }
        }

        enabled.sort(null);
        return List.copyOf(enabled);
    }

    public RegionalBook with(String biome, List<RegionVariant> variants) {

        var updated = new TreeMap<>(biomes);
        updated.put(biome, variants);
        return new RegionalBook(updated);
    }
}
