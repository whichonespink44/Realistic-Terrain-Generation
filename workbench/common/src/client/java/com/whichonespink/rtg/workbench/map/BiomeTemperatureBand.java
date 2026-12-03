package com.whichonespink.rtg.workbench.map;

/**
 * Groups biome base temperatures into bands for the map legend and highlighting.
 *
 * <p>These are display categories for registered biome temperatures. They don't define climate
 * regions or change RTG's biome placement rules.</p>
 */
public enum BiomeTemperatureBand {

    COLD("Cold", "Temperature below 0.15."),
    COOL("Cool", "Temperature 0.15 to below 0.5."),
    TEMPERATE("Temperate", "Temperature 0.5 to below 0.9."),
    WARM("Warm", "Temperature 0.9 to below 1.5."),
    HOT("Hot", "Temperature 1.5 or higher.");
    public final String label, help;

    BiomeTemperatureBand(String label, String help) {

        this.label = label;
        this.help = help;
    }

    public static BiomeTemperatureBand of(float temperature) {

        if (temperature < .15f) {
            return COLD;
        }

        if (temperature < .5f) {
            return COOL;
        }

        if (temperature < .9f) {
            return TEMPERATE;
        }

        if (temperature < 1.5f) {
            return WARM;
        }

        return HOT;
    }
}
