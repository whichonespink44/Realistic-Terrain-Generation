package com.whichonespink.rtg.deeperoceans;

import java.util.List;

import com.google.gson.JsonObject;

import com.whichonespink.rtg.api.definition.DefinitionEdit;
import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionSink;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.api.definition.WorldDefinitionContributor;

/**
 * Applies saved depth adjustments to the startup baseline before data packs override individual fields.
 */
public final class OceanDepthDefinitions implements WorldDefinitionContributor {

    public static final DefinitionKey TERRAIN = new DefinitionKey("rtg:terrain", "rtg:settings");

    @Override
    public JsonObject creationDefaults() {

        return OceanDepthDefaults.load().json();
    }

    @Override
    public void contribute(JsonObject saved, DefinitionView baseline, DefinitionSink sink) {

        OceanDepthSettings settings = OceanDepthSettings.read(saved);
        var coast = baseline.document(TERRAIN).getAsJsonObject("coast");
        double ocean = coast.get("oceanFloor").getAsDouble() - settings.oceanDepth();
        double shelf = coast.get("shelfHeight").getAsDouble() - settings.shelfDepth();
        if (!Double.isFinite(ocean) || !Double.isFinite(shelf)
            || ocean < -30 || ocean > 50 || shelf < 14 || shelf > 62) {
            throw new IllegalArgumentException("Depth adjustments exceed this world's supported terrain range");
        }

        var patch = new JsonObject();
        patch.addProperty("oceanFloor", ocean);
        patch.addProperty("shelfHeight", shelf);
        sink.submit("rtg_deeper_oceans:depth", List.of(new DefinitionEdit(DefinitionEdit.Action.PATCH,
            TERRAIN, "/coast", patch, null)));
    }
}
