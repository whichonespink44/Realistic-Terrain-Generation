package com.whichonespink.rtg.surface.rock;

/**
 * Climate-led snow skin for slope-based rock surfaces.
 */
public record MountainSnowCover(boolean enabled, double coldSnowline, double warmSnowline,
                                double coldTemperature, double warmTemperature, double maximumSlope,
                                double edgeVariation, int depth) {

    public MountainSnowCover {

        if (!Double.isFinite(coldSnowline) || !Double.isFinite(warmSnowline)
            || coldSnowline < -64 || warmSnowline > 512 || coldSnowline > warmSnowline
            || !Double.isFinite(coldTemperature) || !Double.isFinite(warmTemperature)
            || coldTemperature >= warmTemperature || !Double.isFinite(maximumSlope)
            || maximumSlope < 0 || maximumSlope > 85 || !Double.isFinite(edgeVariation)
            || edgeVariation < 0 || edgeVariation > 64 || depth < 1 || depth > 6) {
            throw new IllegalArgumentException("Invalid mountain snow cover settings");
        }
    }

    public static MountainSnowCover defaults() {

        return new MountainSnowCover(true, 190, 336, -.45, .15, 48, 12, 3);
    }

    public double snowline(double temperature, double weather) {

        double climate = Math.clamp((temperature - coldTemperature) / (warmTemperature - coldTemperature), 0, 1);
        climate = climate * climate * (3 - 2 * climate);
        return coldSnowline + (warmSnowline - coldSnowline) * climate
            + edgeVariation * Math.clamp(weather * 2, -1, 1);
    }

    public boolean eligible(int height, double slope) {

        return enabled && height >= coldSnowline - edgeVariation
            && slope <= Math.tan(Math.toRadians(maximumSlope));
    }

    public boolean covers(int height, double slope, double temperature, double weather) {

        return eligible(height, slope) && height >= snowline(temperature, weather);
    }
}
