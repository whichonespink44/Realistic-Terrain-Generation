package com.whichonespink.rtg.surface;

import java.util.Map;
import java.util.Objects;

/**
 * Shared inputs for ordinary and rock mixes. Angles use degrees. Influence and suitability use fractions.
 */
public record TerrainConditions(Distribution distribution, Map<Signal, Condition> conditions,
                                double influence, double minimumSuitability) {

    public enum Distribution {
        NOISE, TERRAIN, NOISE_AND_TERRAIN
    }

    public enum Signal {
        ELEVATION, LOCAL_SLOPE, BROAD_SLOPE, SHELTER, RIVER_INFLUENCE
    }

    public enum Direction {
        LOWER, HIGHER, RANGE
    }

    public TerrainConditions {

        Objects.requireNonNull(distribution);
        conditions = Map.copyOf(conditions);
        fraction(influence);
        fraction(minimumSuitability);
        for (var entry : conditions.entrySet()) {
            entry.getValue().validate(entry.getKey());
        }
    }

    public static TerrainConditions noise() {

        return new TerrainConditions(Distribution.NOISE, Map.of(), .5, .5);
    }

    public boolean needs(Signal signal) {

        if (distribution == Distribution.NOISE) {
            return false;
        }

        Condition condition = conditions.get(signal);
        if (condition == null) {
            return false;
        }

        if (condition.minimum() != null || condition.maximum() != null) {
            return true;
        }

        return condition.preference() != null && condition.preference().weight() > 0
            && (distribution == Distribution.TERRAIN || influence > 0);
    }

    public record Condition(Double minimum, Double maximum, boolean relativeToSea, Preference preference) {

        private void validate(Signal signal) {

            if (relativeToSea && signal != Signal.ELEVATION) {
                throw new IllegalArgumentException("Only elevation can be relative to sea level");
            }

            checkValue(signal, minimum);
            checkValue(signal, maximum);
            if (minimum != null && maximum != null && minimum > maximum) {
                throw new IllegalArgumentException("Reversed terrain limits for " + signal);
            }

            if (preference != null) {
                checkValue(signal, preference.start());
                checkValue(signal, preference.full());
                checkValue(signal, preference.upperFull());
                checkValue(signal, preference.end());
            }
        }
    }

    public record Preference(Direction direction, double start, double full, Double upperFull, Double end,
                             double weight) {

        public Preference {

            if (!Double.isFinite(weight) || weight < 0) {
                throw new IllegalArgumentException("Preference weights must be finite and non-negative");
            }

            boolean valid = switch (direction) {
                case LOWER -> start > full && upperFull == null && end == null;
                case HIGHER -> start < full && upperFull == null && end == null;
                case RANGE -> upperFull != null && end != null && start < full && full <= upperFull && upperFull < end;
            };

            if (!valid) {
                throw new IllegalArgumentException("Invalid terrain preference endpoints");
            }
        }
    }

    private static void fraction(double value) {

        if (!Double.isFinite(value) || value < 0 || value > 1) {
            throw new IllegalArgumentException("Expected a fraction between zero and one");
        }
    }

    private static void checkValue(Signal signal, Double value) {

        if (value == null) {
            return;
        }

        boolean valid = switch (signal) {
            case LOCAL_SLOPE, BROAD_SLOPE -> value >= 0 && value <= 90;
            case RIVER_INFLUENCE -> value >= 0 && value <= 1;
            case ELEVATION, SHELTER -> Double.isFinite(value);
        };

        if (!valid) {
            throw new IllegalArgumentException("Invalid value for " + signal);
        }
    }
}
