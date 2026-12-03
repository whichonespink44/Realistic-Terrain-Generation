package com.whichonespink.rtg.config;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import com.whichonespink.rtg.Rtg;
import com.whichonespink.rtg.biome.BiomeIds;
import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Stores requested biome exclusions and resolves them against available biomes and placement definitions.
 * The constructor copies the requested IDs, while apply validates them when the biome registry and
 * supported placement catalogue are available.
 *
 * <p>Unknown exclusions are ignored with warnings. The fallback must be a registered, supported
 * non-cave biome, otherwise plains is used. The chosen fallback is removed from the exclusion set.
 *
 * <p>Applying exclusions returns updated placement definitions. It doesn't remove terrain or water
 * where an excluded biome would otherwise have been selected.
 */
public record BiomeExclusions(Set<String> excluded, String fallbackBiome) {

    public BiomeExclusions {

        excluded = Set.copyOf(excluded);
    }

    public static BiomeExclusions defaults() {

        return new BiomeExclusions(Set.of(), "minecraft:plains");
    }

    public static BiomeExclusions read(ConfigValues values) {

        return new BiomeExclusions(values.strings("excluded"), values.string("fallback_biome", "minecraft:plains"));
    }

    public PlacementDefinitions apply(PlacementDefinitions definitions, HolderGetter<Biome> registry) {

        var exclusions = new HashSet<String>();
        for (String id : excluded) {
            if (available(id, registry)) {
                exclusions.add(BiomeIds.canonical(id));
            }
            else {
                Rtg.LOGGER.warn("worldgen.json5 biome_exclusions.excluded: unknown biome {}; ignoring entry", id);
            }
        }

        String fallback = BiomeIds.canonical(fallbackBiome);
        var caves = definitions.definition("biome_relationships", BiomeRelationships.class).group(
            "underground_variants");
        if (!available(fallback, registry) || !definitions.biomeIds().contains(fallback)
            || Set.of("minecraft:deep_dark", "minecraft:lush_caves", "minecraft:dripstone_caves",
                "minecraft:sulfur_caves")
            .contains(fallback) || caves.contains(fallback) || caves.contains(fallback.replace("minecraft:", ""))) {
            Rtg.LOGGER.warn(
                "worldgen.json5 biome_exclusions.fallback_biome: {} is not a supported non-cave Overworld biome; using minecraft:plains",
                fallbackBiome);
            fallback = "minecraft:plains";
        }

        exclusions.remove(fallback);
        return definitions.withExclusions(exclusions, fallback);
    }

    private static boolean available(String id, HolderGetter<Biome> registry) {

        var identifier = Identifier.tryParse(id);
        return identifier != null && registry.get(ResourceKey.create(Registries.BIOME, identifier)).isPresent();
    }
}
