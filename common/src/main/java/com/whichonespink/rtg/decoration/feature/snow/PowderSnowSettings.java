package com.whichonespink.rtg.decoration.feature.snow;

public record PowderSnowSettings(int radius, int depth) {

    public PowderSnowSettings {

        radius = Math.clamp(radius, 1, 4);
        depth = Math.clamp(depth, 1, 3);
    }

    public static PowderSnowSettings defaults() {

        return new PowderSnowSettings(2, 1);
    }
}
