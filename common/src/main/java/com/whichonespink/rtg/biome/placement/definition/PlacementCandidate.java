package com.whichonespink.rtg.biome.placement.definition;

import java.util.Set;

import static com.whichonespink.rtg.biome.placement.definition.PlacementJson.id;

/**
 * An authored biome option, its geographic family and the name used by runtime placement comparisons.
 * Authored IDs are namespaced. Runtime names omit the minecraft namespace but retain other namespaces.
 *
 * <p>The factory validates the ID and family before definitions use the candidate. This record doesn't resolve
 * the biome registry or apply exclusions. Those checks happen elsewhere in the placement and biome-source flow.
 */
public record PlacementCandidate(String biome, String family, String runtimeBiome) {

    public static PlacementCandidate of(String biome, String family) {

        if (!Set.of("L", "U", "H", "M", "P", "D", "W", "R", "C", "S", "O", "I", "V").contains(family)) {
            throw new IllegalArgumentException("Unknown terrain family " + family);
        }

        return new PlacementCandidate(id(biome), family, runtimeId(biome));
    }

    public static String runtimeId(String biome) {

        id(biome);
        return biome.startsWith("minecraft:") ? biome.substring(10) : biome;
    }

}
