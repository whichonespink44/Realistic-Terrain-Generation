package com.whichonespink.rtg.biome.placement.cave;

import net.minecraft.world.level.biome.Climate;

import com.whichonespink.rtg.biome.placement.BiomeChoice;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.helper.RegionalChoice;
import com.whichonespink.rtg.generation.noise.RiverRouting;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Selects regional alternatives for initial lush-cave and dripstone-cave choices when their catalogues contain
 * weighted alternatives. BiomePlacement checks eligibility before calling apply. Cave depth qualification
 * belongs to the earlier selection stage, so this class neither checks roof blocks nor creates cave geometry.
 *
 * <p>Selection uses supplied humidity and continentalness, plus a region key derived from the column's climate
 * and seeded woodland field. It performs no terrain sampling itself and keeps the original geographic family
 * when replacing the biome.
 *
 * <p>Each thread reuses one context. Humidity and continentalness refresh on every call, while the region key
 * refreshes only when sampler identity or horizontal block coordinates change. Supplied climate signals must
 * therefore remain consistent within a column. The mutable context is for synchronous selection.
 */
public final class CavePlacement {

    public CavePlacement(PlacementDefinitions definitions) {

        LUSH = definitions.definition("cave_lush_hosts", PlacementCatalogue.class);
        DRIPSTONE = definitions.definition("cave_dripstone_hosts", PlacementCatalogue.class);
        LUSH_ENABLED = LUSH.hasCompetition();
        DRIPSTONE_ENABLED = DRIPSTONE.hasCompetition();
    }

    private final PlacementCatalogue LUSH;
    private final PlacementCatalogue DRIPSTONE;
    private final boolean LUSH_ENABLED;
    private final boolean DRIPSTONE_ENABLED;
    private final ThreadLocal<Context> contexts = ThreadLocal.withInitial(Context::new);

    public boolean eligible(BiomeChoice original) {

        return (LUSH_ENABLED && original.biome().equals("lush_caves"))
            || (DRIPSTONE_ENABLED && original.biome().equals("dripstone_caves"));
    }

    public BiomeChoice apply(Climate.Sampler sampler, int x, int z, TerrainSignals signals,
                             BiomeChoice original) {

        var context = contexts.get();
        context.set(sampler, x, z, signals);
        PlacementCatalogue catalogue = original.biome().equals("lush_caves") ? LUSH : DRIPSTONE;
        String biome = catalogue.select(context).runtimeBiome();
        if (biome.equals(original.biome())) {
            return original;
        }

        return new BiomeChoice(biome, original.family(), "Regional covered cave variant");
    }

    private static final class Context implements PlacementContext {

        private Climate.Sampler sampler;
        private int x;
        private int z;
        private long region;
        private double humidity;
        private double continentalness;

        void set(Climate.Sampler nextSampler, int blockX, int blockZ, TerrainSignals signals) {

            // Vertical queries in the same column reuse the region key, not the selected biome.
            if (sampler != nextSampler || x != blockX || z != blockZ) {
                long seed = 0;
                var routing = RiverRouting.find(nextSampler.weirdness());
                if (routing != null && routing.woodlands() != null) {
                    seed = routing.woodlands().species().seed();
                }

                region = RegionalChoice.key(seed, blockX, blockZ, signals.t(), signals.h());
                sampler = nextSampler;
                x = blockX;
                z = blockZ;
            }

            humidity = signals.h();
            continentalness = signals.c();
        }

        @Override
        public long regionKey() {

            return region;
        }

        @Override
        public double value(Signal signal) {

            return switch (signal) {
                case HUMIDITY -> humidity;
                case CONTINENTALNESS -> continentalness;
                default -> throw new IllegalArgumentException("Unavailable cave signal: " + signal);
            };
        }
    }
}
