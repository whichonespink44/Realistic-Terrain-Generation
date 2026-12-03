package com.whichonespink.rtg.terrain;

import java.util.Map;

import com.google.gson.JsonElement;

/**
 * Retains the original rugged recipe in historical terrain fixtures.
 */
public final class RuggedTerrainBaseline {

    private RuggedTerrainBaseline() {

    }

    public static void restore(Map<String, JsonElement> functions) {

        LakeShorelineBaseline.restore(functions);
        restoreRugged(functions);
    }

    public static void restoreRugged(Map<String, JsonElement> functions) {

        if (!functions.containsKey("complete/rugged_profile")) {
            return;
        }

        var portion = TerrainExpression.mul(
            TerrainExpression.smooth(-.32, .12, TerrainMasks.W),
            TerrainExpression.inv(TerrainExpression.smooth(.15, .25, TerrainMasks.T)));
        var original = TerrainExpression.add(TerrainExpression.ref("rtg:terrain/complete/rugged_ridge"),
            TerrainExpression.mul(portion, TerrainExpression.ref("rtg:terrain/complete/rugged_shoulder_delta")));
        functions.get("complete/rugged_profile").getAsJsonObject().add("argument", original.json());
    }
}
