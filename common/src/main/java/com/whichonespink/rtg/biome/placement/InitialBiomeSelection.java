package com.whichonespink.rtg.biome.placement;

import com.whichonespink.rtg.biome.placement.definition.BiomeRelationships;
import com.whichonespink.rtg.biome.placement.definition.PlacementCatalogue;
import com.whichonespink.rtg.biome.placement.definition.PlacementContext;
import com.whichonespink.rtg.biome.placement.definition.PlacementDecisionTree;
import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementEligibility;
import com.whichonespink.rtg.biome.placement.maritime.CoastalDefinition;
import com.whichonespink.rtg.terrain.TerrainMasks;
import com.whichonespink.rtg.terrain.TerrainSignals;

/**
 * Chooses the initial biome candidate from terrain signals, estimated surface height and the requested block Y.
 * Underground candidates are checked first, followed by islands, marine terrain, freshwater, wetlands, shores
 * and land routing. Placement definitions supply the catalogues and routing rules used by these decisions.
 *
 * <p>This is the starting classification, not the final biome. BiomePlacement supplies shoreline and wetland
 * probe results and applies regional refinements afterwards. Probe classification also uses this selector,
 * but assumes potential shoreline eligibility so it doesn't recursively request shoreline probes.
 *
 * <p>Reusable condition contexts are local to each thread. Nested selections get separate contexts, and sampled
 * signal references are released when a selection finishes. No generated blocks are inspected here.
 */
public final class InitialBiomeSelection {

    public InitialBiomeSelection() {

        this(PlacementDefinitions.baseline());
    }

    public InitialBiomeSelection(PlacementDefinitions definitions) {

        ROCKY_SHORE = definitions.definition("biome_relationships", BiomeRelationships.class).role("rocky_shore");
        COAST = definitions.definition("coastal_policy", CoastalDefinition.class);
        SHELVES = definitions.definition("ocean_shelves", PlacementCatalogue.class);
        BASINS = definitions.definition("ocean_basins", PlacementCatalogue.class);
        SHORES = definitions.definition("shore_variants", PlacementCatalogue.class);
        RIVER_SITE = definitions.definition("river_site", PlacementEligibility.class);
        LAKE_SITE = definitions.definition("lake_site", PlacementEligibility.class);
        FRESHWATER = definitions.definition("freshwater_variants", PlacementCatalogue.class);
        ISLAND_SITE = definitions.definition("island_site", PlacementEligibility.class);
        ISLAND_BIOMES = definitions.definition("island_biomes", PlacementCatalogue.class);
        LAND = definitions.definition("initial_land_routing", PlacementDecisionTree.class);
        WETLAND_SITE = definitions.definition("initial_wetland_site", PlacementEligibility.class);
        WETLAND_VARIANTS = definitions.definition("initial_wetland_variants", PlacementCatalogue.class);
    }

    private final String ROCKY_SHORE;
    final CoastalDefinition COAST;
    private final PlacementCatalogue SHELVES;
    private final PlacementCatalogue BASINS;
    private final PlacementCatalogue SHORES;
    private final PlacementEligibility RIVER_SITE;
    private final PlacementEligibility LAKE_SITE;
    private final PlacementCatalogue FRESHWATER;

    /**
     * Exposes sampled inputs to freshwater conditions. Lake strength is evaluated only when requested.
     */
    private static final class FreshwaterContext implements PlacementContext {

        private TerrainSignals signals;
        private double height;
        private double river;

        FreshwaterContext(TerrainSignals signals, double height, double river) {

            set(signals, height, river);
        }

        FreshwaterContext set(TerrainSignals signals, double height, double river) {

            this.signals = signals;
            this.height = height;
            this.river = river;
            return this;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> signals.t();
                case CONTINENTALNESS -> signals.c();
                case LOCAL_HEIGHT -> height;
                case RIVER_INFLUENCE -> river;
                case LAKE_INFLUENCE -> TerrainMasks.lakeStrength(signals);
                case WETLAND_INFLUENCE -> TerrainMasks.mask("wetlands", signals);
                default -> throw new IllegalArgumentException("Unavailable freshwater signal: " + signal);
            };
        }
    }

    private final PlacementEligibility ISLAND_SITE;
    private final PlacementCatalogue ISLAND_BIOMES;

    private static final class IslandContext implements PlacementContext {

        private double influence;
        private double height;

        IslandContext(double influence, double height) {

            set(influence, height);
        }

        IslandContext set(double influence, double height) {

            this.influence = influence;
            this.height = height;
            return this;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case ISLAND_INFLUENCE -> influence;
                case LOCAL_HEIGHT -> height;
                default -> throw new IllegalArgumentException("Unavailable island signal: " + signal);
            };
        }
    }

    private static final class MarineContext implements PlacementContext {

        private double temperature;
        private double erosion;
        private double mountain;
        private boolean steep;

        MarineContext(double temperature, double erosion, double mountain, boolean steep) {

            set(temperature, erosion, mountain, steep);
        }

        MarineContext set(double temperature, double erosion, double mountain, boolean steep) {

            this.temperature = temperature;
            this.erosion = erosion;
            this.mountain = mountain;
            this.steep = steep;
            return this;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> temperature;
                case EROSION -> erosion;
                case MOUNTAIN_INFLUENCE -> mountain;
                case STEEP_COAST -> steep ? 1 : 0;
                default -> throw new IllegalArgumentException("Unavailable marine signal: " + signal);
            };
        }
    }

    private final PlacementDecisionTree LAND;
    private final PlacementEligibility WETLAND_SITE;
    private final PlacementCatalogue WETLAND_VARIANTS;

    /**
     * Exposes land routing inputs. Only the lowland mask is cached within a routing decision.
     */
    private static final class LandContext implements PlacementContext {

        private TerrainSignals signals;
        private double height, mountain;
        private boolean arid;
        private double lowland = Double.NaN;

        LandContext(TerrainSignals signals, double height, double mountain, boolean arid) {

            set(signals, height, mountain, arid);
        }

        LandContext set(TerrainSignals signals, double height, double mountain, boolean arid) {

            this.signals = signals;
            this.height = height;
            this.mountain = mountain;
            this.arid = arid;
            lowland = Double.NaN;
            return this;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case TEMPERATURE -> signals.t();
                case HUMIDITY -> signals.h();
                case WEIRDNESS -> signals.w();
                case EROSION -> signals.e();
                case LOCAL_HEIGHT -> height;
                case MOUNTAIN_INFLUENCE -> mountain;
                case COLD_REGION_MEMBERSHIP -> coldRegion(signals.t()) ? 1 : 0;
                case ARID_REGIONS_ENABLED -> arid ? 1 : 0;
                case ARID_PROVINCE -> TerrainMasks.aridProvince(signals);
                case MESA_INFLUENCE -> TerrainMasks.aridMesa(signals);
                case PLATEAU_INFLUENCE -> TerrainMasks.mask("plateaus", signals);
                case RUGGED_INFLUENCE -> TerrainMasks.mask("rugged", signals);
                case LOWLAND_INFLUENCE -> {
                    if (Double.isNaN(lowland)) {
                        lowland = TerrainMasks.mask("lowlands", signals);
                    }

                    yield lowland;
                }
                default -> throw new IllegalArgumentException("Unavailable initial land signal: " + signal);
            };
        }
    }

    private static final class InitialWetlandContext implements PlacementContext {

        private double influence;
        private double height;
        private double temperature;

        InitialWetlandContext(double influence, double height, double temperature) {

            set(influence, height, temperature);
        }

        InitialWetlandContext set(double influence, double height, double temperature) {

            this.influence = influence;
            this.height = height;
            this.temperature = temperature;
            return this;
        }

        public double value(Signal signal) {

            return switch (signal) {
                case WETLAND_INFLUENCE -> influence;
                case LOCAL_HEIGHT -> height;
                case TEMPERATURE -> temperature;
                default -> throw new IllegalArgumentException("Unavailable initial wetland signal: " + signal);
            };
        }
    }

    public static final double COLD_REGION = -.45;

    /**
     * Necessary marine condition shared with cheap shoreline-probe rejection.
     */
    public boolean mayBeMarine(double continentalness) {

        return COAST.mayBeMarine(continentalness);
    }

    public static boolean coldRegion(double temperature) {

        return temperature < COLD_REGION;
    }

    private static BiomeChoice pick(String biome, String family, String reason) {

        return new BiomeChoice(biome, family, reason);
    }

    public BiomeChoice choose(TerrainSignals s, double height, int y) {

        return choose(s, height, y, false, false, false, true, false);
    }

    /**
     * Classifies potential surface ownership. Shore connectivity is checked separately by the probes.
     */
    BiomeChoice classifySurfaceForProbe(TerrainSignals signals, double height) {

        return choose(signals, height, 320, false, true, false, true, false);
    }

    BiomeChoice choose(TerrainSignals s, double height, int y, boolean aridRegions, boolean coastal,
                       boolean steepCoast, boolean allowWetlands, boolean enclosedWetland) {

        Contexts contexts = CONTEXTS.get();
        if (contexts.busy) {
            contexts = new Contexts();
        }

        contexts.busy = true;
        try {
            return chooseWithContexts(s, height, y, aridRegions, coastal, steepCoast, allowWetlands,
                enclosedWetland, contexts);
        }
        finally {
            contexts.freshwater.signals = null;
            contexts.land.signals = null;
            contexts.busy = false;
        }
    }

    private final ThreadLocal<Contexts> CONTEXTS = ThreadLocal.withInitial(Contexts::new);

    /**
     * Condition inputs reused by synchronous selections on one thread. A nested selection gets its own set
     * while this one is busy, so it can't overwrite inputs that the outer selection still needs.
     */
    private static final class Contexts {

        private boolean busy;
        private final IslandContext island = new IslandContext(0, 0);
        private final MarineContext marine = new MarineContext(0, 0, 0, false);
        private final FreshwaterContext freshwater = new FreshwaterContext(null, 0, 0);
        private final InitialWetlandContext wetland = new InitialWetlandContext(0, 0, 0);
        private final LandContext land = new LandContext(null, 0, 0, false);
    }

    private BiomeChoice chooseWithContexts(TerrainSignals s, double height, int y, boolean aridRegions,
                                           boolean coastal, boolean steepCoast, boolean allowWetlands,
                                           boolean enclosedWetland, Contexts contexts) {

        double c = s.c(), e = s.e(), t = s.t(), h = s.h(), w = s.w();
        double mountains = TerrainMasks.mask("mountains", s), wet = TerrainMasks.mask("wetlands", s),
            river = TerrainMasks.mask("rivers", s), island = TerrainMasks.mask("islands", s);

        // Cave candidates require depth below the estimated surface. This does not check for actual roof blocks.
        if (y < height - 40 && y < 64) {
            if (y < -20 && e < -.35) {
                return pick("deep_dark", "V", "Deep covered rugged province");
            }

            if (w < -.45 && e > .15 && c > -.15) {
                return pick("sulfur_caves", "V", "Covered sulfur province");
            }

            if (h > .35) {
                return pick("lush_caves", "V", "Moist covered province");
            }

            if (c > .25 && h < .15) {
                return pick("dripstone_caves", "V", "Inland covered province");
            }
        }

        var islandContext = contexts.island.set(island, height);
        if (ISLAND_SITE.matches(islandContext)) {
            var selected = ISLAND_BIOMES.select(islandContext);
            return pick(selected.runtimeBiome(), selected.family(), "Shared offshore island uplift");
        }

        if (!enclosedWetland && COAST.marineBed(height, c, river, wet)) {
            boolean deep = height < COAST.deepHeight;
            var selected = (deep ? BASINS : SHELVES).select(contexts.marine.set(t, e, mountains, steepCoast));
            return pick(selected.runtimeBiome(), selected.family(), "Submerged marine terrain");
        }

        var freshwater = contexts.freshwater.set(s, height, river);
        if (RIVER_SITE.matches(freshwater)) {
            var selected = FRESHWATER.select(freshwater);
            return pick(selected.runtimeBiome(), selected.family(), "Shared wet channel");
        }

        if (LAKE_SITE.matches(freshwater)) {
            var selected = FRESHWATER.select(freshwater);
            return pick(selected.runtimeBiome(), selected.family(), "Independent inland lake basin");
        }

        if (allowWetlands) {
            var wetland = contexts.wetland.set(wet, height, t);
            if (enclosedWetland || WETLAND_SITE.matches(wetland)) {
                var selected = WETLAND_VARIANTS.select(wetland);
                return pick(selected.runtimeBiome(), selected.family(), "Shared shallow wetland");
            }
        }

        if (coastal && COAST.shoreHeight(height)) {
            var selected = SHORES.select(contexts.marine.set(t, e, mountains, steepCoast));
            return pick(selected.runtimeBiome(), selected.family(),
                selected.runtimeBiome().equals(ROCKY_SHORE) ? "Rocky coastal margin" : "Low coastal margin");
        }

        var selected = LAND.select(contexts.land.set(s, height, mountains, aridRegions));
        return pick(selected.candidate().runtimeBiome(), selected.candidate().family(), selected.reason());
    }

    BiomeChoice channelContinuation(TerrainSignals signals, double height) {

        var water = new FreshwaterContext(signals, height, TerrainMasks.mask("rivers", signals));
        var selected = FRESHWATER.select(water);
        return pick(selected.runtimeBiome(), selected.family(), "River continues through an enclosed shelf");
    }

}
