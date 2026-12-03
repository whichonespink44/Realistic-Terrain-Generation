package com.whichonespink.rtg.config;


/**
 * Stores structure exposure and Trail Ruins marker switches from worldgen.json5.
 * StructurePlacementPolicy uses the portal, mineshaft, shipwreck and ocean-ruin switches to filter
 * candidates. Trail Ruins uses separate buried-placement and marker handling.
 *
 * <p>These are policy inputs, not one shared enclosure test. The consuming code decides whether to
 * use a height limit, sampled water checks or block-level clipping. Disabling a restriction restores
 * native eligibility rather than guaranteeing a structure.
 */
public record StructurePolicies(boolean suppressExposedTrailRuins, boolean suppressTrailRuinsMarker,
                                boolean suppressExposedRuinedPortals, boolean suppressExposedShipwrecks,
                                boolean suppressExposedOceanRuins, boolean suppressExposedMineshafts) {

    public static StructurePolicies defaults() {

        return new StructurePolicies(false, false, false, true, true, true);
    }

    public static StructurePolicies read(ConfigValues values) {

        return new StructurePolicies(values.bool("suppress_exposed_trail_ruins", false),
            values.bool("suppress_trail_ruins_marker", false), values.bool("suppress_exposed_ruined_portals", false),
            values.bool("suppress_exposed_shipwrecks", true), values.bool("suppress_exposed_ocean_ruins", true),
            values.bool("suppress_exposed_mineshafts", true));
    }
}
