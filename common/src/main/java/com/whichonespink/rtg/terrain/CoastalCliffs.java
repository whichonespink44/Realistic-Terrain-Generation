package com.whichonespink.rtg.terrain;

import static com.whichonespink.rtg.terrain.TerrainExpression.abs;
import static com.whichonespink.rtg.terrain.TerrainExpression.blend;
import static com.whichonespink.rtg.terrain.TerrainExpression.inv;
import static com.whichonespink.rtg.terrain.TerrainExpression.mul;
import static com.whichonespink.rtg.terrain.TerrainExpression.signal;
import static com.whichonespink.rtg.terrain.TerrainExpression.smooth;

import com.whichonespink.rtg.generation.settings.GenerationSettings.CliffHeights;

/**
 * Shares coastal cliff eligibility between the terrain profile and native surface treatment.
 * A bounded ledge raises selected shorelines without pulling mountains towards the sea. River corridors,
 * wetlands and islands retain their existing profiles. Selection never queries final biomes.
 */
public final class CoastalCliffs {

    private static final TerrainExpression REGION = inv(smooth(-.25, -.12, signal("e")));
    private static final TerrainExpression ELIGIBILITY = mul(REGION,
        mul(smooth(.18, .45, abs(signal("r"))),
            mul(inv(TerrainMasks.MASKS.get("wetlands")),
                mul(inv(TerrainMasks.MASKS.get("islands")), inv(TerrainMasks.LAKE)))));

    private CoastalCliffs() {

    }

    public static boolean enabled() {

        return !Boolean.getBoolean("rtg.disableCoastalCliffs");
    }

    static TerrainExpression shape(TerrainExpression sea, TerrainExpression inland,
                                   TerrainExpression land, double oceanAt, double landAt, double seaLevel) {

        return shape(sea, inland, land, oceanAt, landAt, seaLevel, CliffHeights.defaults());
    }

    static TerrainExpression shape(TerrainExpression sea, TerrainExpression inland,
                                   TerrainExpression land, double oceanAt, double landAt, double seaLevel,
                                   CliffHeights cliffs) {

        if (!enabled()) {
            return blend(sea, inland, land);
        }

        TerrainExpression original = blend(sea, inland, land);

        double span = landAt - oceanAt;

        // 1 around coastlines down to 0 elsewhere
        TerrainExpression coastal = mul(
            smooth(oceanAt, oceanAt + span * 0.15, signal("c")),
            inv(smooth(landAt - span * .2, landAt, signal("c")))
        );

        return new TerrainExpression("coastal_cliff", seaLevel, null, original, mul(ELIGIBILITY, coastal), 0, cliffs);
    }

    public static boolean surfaceCandidate(TerrainSignals signals, double oceanAt, double landAt) {

        double position = (signals.c() - oceanAt) / (landAt - oceanAt);
        return position > 0 && position < 1 && ELIGIBILITY.eval(signals) >= .35;
    }
}
