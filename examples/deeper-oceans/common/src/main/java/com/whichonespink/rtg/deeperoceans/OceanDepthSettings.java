package com.whichonespink.rtg.deeperoceans;

import com.google.gson.JsonObject;

/**
 * Creation choices expressed as blocks below RTG's baseline. Positive adjustments deepen the sea floor,
 * negative adjustments raise it. These are terrain parameters, not a guaranteed water depth at each block.
 */
public record OceanDepthSettings(int schemaVersion, int oceanDepth, int shelfDepth) {

    public static final int OCEAN_MIN = -23;
    public static final int OCEAN_MAX = 57;
    public static final int SHELF_MIN = -13;
    public static final int SHELF_MAX = 35;

    public OceanDepthSettings {

        if (schemaVersion != 1 || oceanDepth < OCEAN_MIN || oceanDepth > OCEAN_MAX
            || shelfDepth < SHELF_MIN || shelfDepth > SHELF_MAX) {
            throw new IllegalArgumentException("Unsupported Deeper Oceans settings or depth adjustment");
        }
    }

    public static OceanDepthSettings defaults() {

        return new OceanDepthSettings(1, 17, 9);
    }

    public JsonObject json() {

        JsonObject value = new JsonObject();
        value.addProperty("schemaVersion", schemaVersion);
        value.addProperty("oceanDepth", oceanDepth);
        value.addProperty("shelfDepth", shelfDepth);
        return value;
    }

    public static OceanDepthSettings read(JsonObject value) {

        return new OceanDepthSettings(integer(value, "schemaVersion"), integer(value, "oceanDepth"),
            integer(value, "shelfDepth"));
    }

    private static int integer(JsonObject value, String key) {

        if (!value.has(key) || !value.get(key).isJsonPrimitive() || !value.getAsJsonPrimitive(key).isNumber()) {
            throw new IllegalArgumentException("Expected an integer for " + key);
        }

        return value.get(key).getAsBigDecimal().intValueExact();
    }

    public static String label(int adjustment) {

        if (adjustment == 0) {
            return "Normal RTG depth";
        }

        String unit = Math.abs(adjustment) == 1 ? " block " : " blocks ";
        String direction = adjustment > 0 ? "deeper" : "shallower";
        return Math.abs(adjustment) + unit + direction;
    }
}
