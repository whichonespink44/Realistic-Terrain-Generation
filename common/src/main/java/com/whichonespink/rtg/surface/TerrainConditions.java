package com.whichonespink.rtg.surface;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Shared inputs for ordinary and rock mixes. Angles use degrees. Influence and suitability use fractions.
 */
public record TerrainConditions(Distribution distribution, Map<Signal, Condition> conditions,
                                double influence, double minimumSuitability) {

    private static final TerrainConditions DEFAULT = new TerrainConditions(Distribution.NOISE, Map.of(), .5, .5);
    private static final Signal[] SIGNALS = Signal.values();

    public enum Distribution {
        NOISE, TERRAIN, NOISE_AND_TERRAIN
    }

    public enum Signal {
        ELEVATION, LOCAL_SLOPE, BROAD_SLOPE, SHELTER, RIVER_INFLUENCE, VALLEY_INFLUENCE, LAKE_INFLUENCE, ENCLOSURE
    }

    public enum Direction {
        LOWER, HIGHER, RANGE
    }

    public TerrainConditions {

        Objects.requireNonNull(distribution);
        var ordered = new EnumMap<Signal, Condition>(Signal.class);
        ordered.putAll(conditions);
        conditions = Collections.unmodifiableMap(ordered);
        fraction(influence);
        fraction(minimumSuitability);
        for (var entry : conditions.entrySet()) {
            entry.getValue().validate(entry.getKey());
        }
    }

    public static TerrainConditions noise() {

        return DEFAULT;
    }

    public TerrainConditions with(Signal signal, Condition condition) {

        var copy = new EnumMap<Signal, Condition>(Signal.class);
        copy.putAll(conditions);
        copy.put(signal, condition);
        return new TerrainConditions(distribution, copy, influence, minimumSuitability);
    }

    public boolean hasPreferences() {

        for (var condition : conditions.values()) {
            if (condition.preference() != null && condition.preference().weight() > 0) {
                return true;
            }
        }

        return false;
    }

    // A negative result rejects the column. Without a preference every eligible column qualifies.
    double suitability(SurfaceTerrain terrain, int x, int z, int seaLevel) {

        double total = 0;
        double weights = 0;
        for (Signal signal : SIGNALS) {
            if (!needs(signal)) {
                continue;
            }

            var condition = conditions.get(signal);
            double value = terrain.sample(signal, x, z, condition.relativeToSea() ? seaLevel : 0);
            if (condition.minimum() != null && value < condition.minimum()
                || condition.maximum() != null && value > condition.maximum()) {
                return -1;
            }

            var preference = condition.preference();
            if (preference != null && preference.weight() > 0) {
                total += preference.score(value) * preference.weight();
                weights += preference.weight();
            }
        }

        if (weights == 0) {
            return distribution == Distribution.TERRAIN ? 1 : .5;
        }

        return total / weights;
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

        private static double ramp(double value, double from, double to) {

            double t = Math.clamp((value - from) / (to - from), 0, 1);
            return t * t * (3 - 2 * t);
        }

        double score(double value) {

            if (direction == Direction.RANGE && value > upperFull) {
                return ramp(value, end, upperFull);
            }

            return ramp(value, start, full);
        }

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
            case RIVER_INFLUENCE, VALLEY_INFLUENCE, LAKE_INFLUENCE -> value >= 0 && value <= 1;
            case ELEVATION, SHELTER, ENCLOSURE -> Double.isFinite(value);
        };

        if (!valid) {
            throw new IllegalArgumentException("Invalid value for " + signal);
        }
    }
}
