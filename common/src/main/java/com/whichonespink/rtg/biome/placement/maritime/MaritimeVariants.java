package com.whichonespink.rtg.biome.placement.maritime;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Applies regional variants to already selected beaches and offshore island biomes. BiomePlacement decides
 * when to call the beach path, after shoreline classification. This class doesn't establish shore connectivity.
 *
 * <p>Each path is enabled only when its catalogue has weighted alternatives. Beach selection uses supplied
 * climate signals and a regional key. Mushroom-field replacements delegate to IslandPlacement so connected
 * uplift sites can share a biome. Other island inputs return unchanged.
 *
 * <p>A replacement keeps the original geographic family. Both paths derive their seed from the sampler's
 * woodland fields when available and use zero otherwise. Coordinates are horizontal block coordinates.
 */
public final class MaritimeVariants {

    public MaritimeVariants(PlacementDefinitions definitions) {

        BEACH = definitions.definition("beach_hosts", PlacementCatalogue.class);
        var islandCatalogue = definitions.definition("island_hosts", PlacementCatalogue.class);
        BEACH_ENABLED = BEACH.hasCompetition();
        ISLAND_ENABLED = islandCatalogue.hasCompetition();
        islands = new IslandPlacement(islandCatalogue);
    }

    private final PlacementCatalogue BEACH;
    private final IslandPlacement islands;
    private final boolean BEACH_ENABLED;
    private final boolean ISLAND_ENABLED;

    private record Context(double temperature, double humidity, long regionKey) implements PlacementContext {

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case HUMIDITY -> humidity;
                default -> throw new IllegalArgumentException("Unavailable maritime signal: " + signal);
            };
        }
    }

    public boolean enabledBeach(BiomeChoice original) {

        return BEACH_ENABLED && original.biome().equals("beach");
    }

    public BiomeChoice beach(Climate.Sampler sampler, int x, int z, TerrainSignals signals,
                             BiomeChoice original) {

        double temperature = signals.t();
        double humidity = signals.h();
        long region = RegionalChoice.key(seed(sampler), x, z, temperature, humidity);
        return variant(original, BEACH.select(new Context(temperature, humidity, region)).runtimeBiome());
    }

    public BiomeChoice islandVariant(Climate.Sampler sampler, int x, int z, BiomeChoice original) {

        if (ISLAND_ENABLED && original.biome().equals("mushroom_fields")) {
            return variant(original, islands.biome(sampler, x, z));
        }

        return original;
    }

    private static BiomeChoice variant(BiomeChoice original, String biome) {

        if (biome.equals(original.biome())) {
            return original;
        }

        return new BiomeChoice(biome, original.family(), "Regional maritime variant");
    }

    private static long seed(Climate.Sampler sampler) {

        var routing = RiverRouting.find(sampler.weirdness());
        if (routing != null && routing.woodlands() != null) {
            return routing.woodlands().species().seed();
        }

        return 0;
    }
}
