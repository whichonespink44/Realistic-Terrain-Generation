package com.whichonespink.rtg.config.ui;

import java.util.HashSet;
import java.util.List;

import com.google.gson.JsonObject;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;

/**
 * Checks the colour editor's catalogue against available biomes and configured overrides.
 *
 * <p>Covers missing mods, deduplication, display-name sorting and search filters, both with and without a server
 * connection. A catalogue keeps its snapshot until a new screen builds another one.
 */
public final class ColourBiomeCatalogueTest {

    public static void run(ClientGameTestContext context) {

        context.runOnClient(ColourBiomeCatalogueTest::checkCatalogue);
    }

    private static void checkCatalogue(Minecraft client) {

        var root = new JsonObject();
        var biomes = new JsonObject();
        var namespaces = new JsonObject();
        root.add("biomes", biomes);
        root.add("namespaces", namespaces);
        biomes.add("missing:test_biome", new JsonObject());
        biomes.add("minecraft:plains", new JsonObject());
        namespaces.add("absent_mod", new JsonObject());
        var catalogue = new ColourBiomeCatalogue(client, root);
        var available = new HashSet<String>();
        if (client.getConnection() == null) {
            available.addAll(PlacementDefinitions.baseline().biomeIds());
        }
        else {
            for (var holder : client.getConnection().registryAccess().lookupOrThrow(Registries.BIOME)
                .listElements().toList()) {
                available.add(holder.key().identifier().toString());
            }
        }

        available.addAll(biomes.keySet());
        require(new HashSet<>(catalogue.biomes()).equals(available), "Catalogue combines available and configured IDs");
        require(catalogue.biomes().size() == available.size(), "Duplicate registry/configured IDs occur once");
        require(catalogue.mods().containsAll(List.of("minecraft", "missing", "absent_mod")),
            "Configured namespaces remain available even without installed biomes");
        String previous = "";
        for (String id : catalogue.biomes()) {
            String name = ColourBiomeCatalogue.biomeName(id);
            require(String.CASE_INSENSITIVE_ORDER.compare(previous, name) <= 0, "Biomes sort by display name");
            previous = name;
        }

        require(catalogue.matching("missing", " TEST BIOME ").equals(List.of("missing:test_biome")),
            "Search trims and matches display names case-insensitively within a mod");
        require(catalogue.matching("", "missing:test_").equals(List.of("missing:test_biome")),
            "Search also matches namespaced IDs");
        require(catalogue.matching("minecraft", "missing:test_").isEmpty(), "Mod filter restricts search results");
        biomes.add("later:new_biome", new JsonObject());
        require(!catalogue.biomes().contains("later:new_biome"), "Catalogue retains its screen-instance snapshot");
        require(new ColourBiomeCatalogue(client, root).biomes().contains("later:new_biome"),
            "A new screen receives a fresh catalogue");
        require(ColourBiomeCatalogue.modName("minecraft").equals("Minecraft"), "Vanilla has a friendly mod name");
        require(ColourBiomeCatalogue.modName("absent_mod").equals("absent_mod"), "Missing mods fall back to their ID");
        System.out.println("SMOKE PASS: colour catalogue with connection=" + (client.getConnection() != null));
    }

    private static void require(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
