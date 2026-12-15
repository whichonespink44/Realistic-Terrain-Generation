package com.whichonespink.rtg.biome.placement.definition;

/**
 * Supplies a placement stage's inputs to compiled conditions without tying those conditions to terrain queries.
 * The shared signal names cover several stages, but each context only provides the inputs its stage supports.
 * Definitions must request signals that are available from the context they're evaluated against.
 *
 * <p>Implementations may expose sampled regional values or calculate local inputs when requested. Calling value
 * isn't a guarantee that the result is cached or that no terrain sampling occurs. Regional competition also
 * requires a stable region key, which ordinary condition-only contexts don't have to supply.
 */
public interface PlacementContext {

    enum Signal {
        TEMPERATURE, HUMIDITY, OPENNESS, SPECIES, MATURITY, SLOPE, REGIONAL_HEIGHT, MESA_INFLUENCE, PLATEAU_INFLUENCE,
        EROSION, LOCAL_TEMPERATURE, LOCAL_HUMIDITY, LOCAL_HEIGHT, WETLAND_INFLUENCE, WATER_FRACTION, SUPPORT_COUNT,
        PARTICIPANT_COUNT, VARIANT_SUPPORT, TROPICAL_SUPPORT, WETLAND_SUPPORT, WETLAND_CORE_SPAN, COLD_SUPPORT,
        ICE_SUPPORT, SNOWY_SUPPORT, COLD_REGION_MEMBERSHIP, LOCAL_SLOPE, MOUNTAIN_CORE, MOUNTAIN_FOOTPRINT,
        REGIONAL_RELIEF, PROMINENCE, EXPOSURE, MOUNTAIN_INFLUENCE, STEEP_COAST, CONTINENTALITY, RIVER_INFLUENCE,
        LAKE_INFLUENCE, ISLAND_INFLUENCE, WEIRDNESS, ARID_PROVINCE, RUGGED_INFLUENCE, LOWLAND_INFLUENCE
    }

    double value(Signal signal);

    /**
     * Stable area identity within a seed. Only stages supporting regional competition supply it.
     */
    default long regionKey() {

        throw new IllegalStateException("Regional competition unavailable in this stage");
    }
}
