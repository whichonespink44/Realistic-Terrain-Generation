package com.whichonespink.rtg.compat.biomesoplenty;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.placement.definition.PlacementIntegration;

/**
 * Adds RTG's authored Biomes O' Plenty placement candidates when that mod is installed.
 *
 * <p>Bundled integration documents supply biome IDs, habitat alternatives and group memberships. Each
 * resource also receives the default memberships for its placement family. References use registry IDs
 * without importing Biomes O' Plenty classes, and the integration contributes nothing when the mod is absent.
 */
public final class BopPlacementIntegration implements PlacementIntegration {

    @Override
    public void contribute(PlacementIntegration.Contributions definitions) {

        if (!definitions.modLoaded("biomesoplenty")) {
            return;
        }

        definitions.addBiome("biomesoplenty:volcanic_plains");
        contribute(definitions, "cave_lush", "cave_lush_hosts", List.of("underground_variants"));
        contribute(definitions, "cave_dripstone", "cave_dripstone_hosts", List.of("underground_variants"));
        contribute(definitions, "volcanic", "volcanic_provinces", List.of());
        contribute(definitions, "beaches", "beach_hosts", List.of());
        contribute(definitions, "islands", "island_hosts", List.of());
        contribute(definitions, "cold_country", "woodland_hosts", List.of("woodland_sources", "soft_mountain_faces"));
        contribute(definitions, "woodlands", "woodland_hosts", List.of("woodland_sources", "soft_mountain_faces"));
        contribute(definitions, "wetlands", "wetland_hosts", List.of("wetland_sources"));
        contribute(definitions, "tropical", "tropical_hosts",
            List.of("tropical_sources", "soft_mountain_faces", "wetland_expansion_sources"));
        contribute(definitions, "subtropics", "woodland_hosts",
            List.of("woodland_sources", "soft_mountain_faces", "wetland_expansion_sources"));
        contribute(definitions, "dry_country", "hot_dry_hosts",
            List.of("hot_dry_sources", "soft_mountain_faces"));
        contribute(definitions, "open_country", "woodland_hosts",
            List.of("woodland_sources", "soft_mountain_faces"));
    }

    private static void contribute(PlacementIntegration.Contributions definitions, String resource,
                                   String catalogue, List<String> defaultMemberships) {

        String path = "/data/rtg/integrations/biomesoplenty/" + resource + ".json";
        try (var stream = BopPlacementIntegration.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Missing " + path);
            }

            var document = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                .getAsJsonObject();
            for (var entry : document.getAsJsonArray("biomes")) {
                var biome = entry.getAsJsonObject();
                var memberships = new ArrayList<String>(defaultMemberships);
                for (var membership : biome.getAsJsonArray("memberships")) {
                    memberships.add(membership.getAsString());
                }

                definitions.addBiome(biome.get("biome").getAsString(), memberships.toArray(String[]::new));
                var candidate = new JsonObject();
                for (String key : List.of("biome", "family", "weight", "when")) {
                    candidate.add(key, biome.get(key).deepCopy());
                }

                for (var group : biome.getAsJsonArray("habitats")) {
                    definitions.addAlternative(catalogue, group.getAsString(), candidate);
                }
            }
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot load " + path, exception);
        }
    }
}
