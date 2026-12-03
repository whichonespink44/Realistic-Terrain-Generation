package com.whichonespink.rtg.biome.placement.definition;

import com.google.gson.JsonObject;

/**
 * Fabric's rtg-placement entrypoint for adding biome memberships, catalogue groups and candidates to the
 * bundled baseline. Automatic assembly invokes integrations in provider ID order before compiling the rules.
 *
 * <p>The contribution interface exposes definition edits and mod-presence checks, not terrain sampling or
 * world mutation. Contribution handles expire when the callback returns, and supplied JSON is copied when
 * it's added. Validation of the completed definitions happens after contributions have been collected.
 *
 * <p>This is an internal integration contract, not a version-stable third-party API.
 */
public interface PlacementIntegration {

    void contribute(Contributions definitions);

    /**
     * Additive edits available during one contribution callback. Existing definitions can't be replaced through this interface.
     */
    public interface Contributions {

        boolean modLoaded(String id);

        void addBiome(String biome, String... memberships);

        void addGroup(String catalogue, JsonObject group);

        void addCandidate(String catalogue, String group, JsonObject candidate);

        void addAlternative(String catalogue, String group, JsonObject candidate);
    }

}
