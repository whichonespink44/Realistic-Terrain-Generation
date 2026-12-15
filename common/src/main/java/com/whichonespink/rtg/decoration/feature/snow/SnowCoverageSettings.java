package com.whichonespink.rtg.decoration.feature.snow;

public record SnowCoverageSettings(boolean enabled, double amount, double scale) {

    public SnowCoverageSettings {

        if (!Double.isFinite(amount) || amount < 0 || amount > 1
            || !Double.isFinite(scale) || scale < 8 || scale > 512) {
            throw new IllegalArgumentException("Invalid snow coverage settings");
        }
    }

    public static SnowCoverageSettings defaults() {

        return new SnowCoverageSettings(false, .8, 24);
    }
}
