package com.whichonespink.rtg.surface;

/**
 * Snow cover limits and climate interpolation for terrestrial surfaces.
 */
public record SnowLineSettings(boolean enabled, double coldSnowline, double warmSnowline,
                               double coldTemperature, double warmTemperature, double maximumSlope,
                               double edgeVariation, int depth) {

    public SnowLineSettings {

        if (!Double.isFinite(coldSnowline) || !Double.isFinite(warmSnowline)
            || coldSnowline < -64 || warmSnowline > 512 || coldSnowline > warmSnowline
            || !Double.isFinite(coldTemperature) || !Double.isFinite(warmTemperature)
            || coldTemperature >= warmTemperature || !Double.isFinite(maximumSlope)
            || maximumSlope < 0 || maximumSlope > 85 || !Double.isFinite(edgeVariation)
            || edgeVariation < 0 || edgeVariation > 64 || depth < 1 || depth > 6) {
            throw new IllegalArgumentException("Invalid snowline settings");
        }
    }

    public double snowline(double temperature, double weather) {

        double climate = Math.clamp((temperature - coldTemperature) / (warmTemperature - coldTemperature), 0, 1);
        climate = climate * climate * (3 - 2 * climate);
        return coldSnowline + (warmSnowline - coldSnowline) * climate
            + edgeVariation * Math.clamp(weather * 2, -1, 1);
    }
}
