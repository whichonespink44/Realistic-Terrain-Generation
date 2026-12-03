package com.whichonespink.rtg.terrain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.whichonespink.rtg.terrain.TerrainExpression.abs;
import static com.whichonespink.rtg.terrain.TerrainExpression.constant;
import static com.whichonespink.rtg.terrain.TerrainExpression.inv;
import static com.whichonespink.rtg.terrain.TerrainExpression.mul;
import static com.whichonespink.rtg.terrain.TerrainExpression.signal;
import static com.whichonespink.rtg.terrain.TerrainExpression.smooth;

/**
 * Defines the geographic influences shared by terrain construction and biome selection.
 *
 * <p>Each mask combines values from {@link TerrainSignals} into a weight for a kind of country, such as
 * mountains, wetlands or river valleys. These influences can overlap. They aren't an exclusive map of
 * biome IDs, nor do they guarantee that a particular biome will be selected.
 *
 * <p>{@link TerrainBuilder} writes the shared expressions into density-function resources. Biome
 * selection evaluates them directly at sampled positions, including the additional mountain, arid and
 * lake influences exposed here. Changes to these expressions can therefore affect both the shape of the
 * land and where biomes are eligible, even when the biome placement rules themselves are unchanged.
 */
public final class TerrainMasks {

    static final TerrainExpression C = signal("c");
    static final TerrainExpression E = signal("e");
    static final TerrainExpression T = signal("t");
    static final TerrainExpression H = signal("h");
    static final TerrainExpression W = signal("w");
    static final TerrainExpression R = signal("r");
    private static final TerrainExpression LOW = smooth(.05, .4, E);
    static final TerrainExpression MOUNTAIN = inv(smooth(-.65, -.30, E));

    // Strength inside existing mountain provinces. Doesn't seed a new mountain region.
    static final TerrainExpression MAJOR_MOUNTAIN = smooth(.35, .80, MOUNTAIN);

    public static double majorMountain(TerrainSignals s) {

        return MAJOR_MOUNTAIN.eval(s);
    }

    private static final TerrainExpression RUGGED = mul(smooth(-.48, -.22, E), inv(smooth(-.10, .08, E)));
    private static final TerrainExpression HOT = smooth(.15, .5, T), DRY = inv(smooth(-.2, .15, H));
    private static final TerrainExpression PLATEAU = mul(mul(HOT, DRY),
        mul(smooth(-.35, -.12, E), inv(smooth(.12, .35, E))));
    private static final TerrainExpression DESERT = mul(mul(HOT, DRY), LOW);
    static final TerrainExpression ARID_PROVINCE = mul(smooth(.15, .4, T), inv(smooth(-.18, .05, H)));
    static final TerrainExpression ARID_MESA = inv(smooth(-.20, .12, E));

    public static double aridProvince(TerrainSignals s) {

        return ARID_PROVINCE.eval(s);
    }

    public static double aridMesa(TerrainSignals s) {

        return ARID_MESA.eval(s);
    }

    private static final TerrainExpression WET = mul(mul(smooth(.12, .45, H), LOW),
        mul(smooth(-.12, .02, C), inv(smooth(.15, .40, C))));

    // River eligibility fades near oceans and mountains, but has no additional inland limit.
    static final TerrainExpression RIVER_ROOM = constant(1);

    // Independent freshwater basins, favouring gentle inland country.
    static final TerrainExpression LAKE = mul(smooth(.24, .58, signal("l")),
        mul(smooth(.10, .25, C), smooth(-.10, .22, E)));

    public static double lakeStrength(TerrainSignals s) {

        return LAKE.eval(s);
    }

    private static final TerrainExpression RIVER_DISTANCE = abs(R);
    private static final TerrainExpression RIVER = mul(inv(smooth(.030, .130, RIVER_DISTANCE)),
        mul(RIVER_ROOM, mul(smooth(-.08, .04, C), inv(MOUNTAIN))));
    private static final TerrainExpression VALLEY = mul(inv(smooth(.08, .46, RIVER_DISTANCE)),
        mul(RIVER_ROOM, mul(smooth(-.08, .04, C), inv(MOUNTAIN))));
    private static final TerrainExpression ISLAND = mul(inv(smooth(-.65, -.42, C)),
        mul(smooth(.32, .56, W), smooth(.05, .35, E)));
    static final Map<String, TerrainExpression> MASKS = Map.of("lowlands", LOW, "rugged", RUGGED, "mountains", MOUNTAIN,
        "plateaus", PLATEAU, "arid", DESERT, "wetlands", WET, "rivers", RIVER, "valleys", VALLEY, "islands", ISLAND);

    public static Map<String, Double> masks(TerrainSignals s) {

        var out = new LinkedHashMap<String, Double>();
        var entries = new ArrayList<>(MASKS.entrySet());
        entries.sort(Map.Entry.comparingByKey());
        for (var entry : entries) {
            out.put(entry.getKey(), entry.getValue().eval(s));
        }

        return out;
    }

    public static double mask(String key, TerrainSignals s) {

        return MASKS.get(key).eval(s);
    }
}
