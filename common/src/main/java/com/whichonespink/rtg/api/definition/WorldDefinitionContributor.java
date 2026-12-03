package com.whichonespink.rtg.api.definition;

import com.google.gson.JsonObject;

/**
 * Supplies creation-only choices and world-scoped edits through rtg-world-definitions.
 *
 * <p>Defaults are requested only for new RTG worlds. Existing worlds without saved choices don't opt in.
 * Settings are plain JSON retained when the addon is removed. Contributions run before data packs and
 * receive the unmodified baseline, so adjustments must be computed afresh rather than accumulated.
 */
public interface WorldDefinitionContributor {

    JsonObject creationDefaults();

    void contribute(JsonObject settings, DefinitionView baseline, DefinitionSink definitions);
}
