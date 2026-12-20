package com.whichonespink.rtg.region;

/**
 * A stable regional identity and its relative assignment frequency.
 */
public record RegionVariant(String id, String name, double weight) implements Comparable<RegionVariant> {

    public RegionVariant(String id, double weight) {

        this(id, id, weight);
    }

    public RegionVariant {

        if (name == null || name.isBlank() || name.length() > 80) {
            throw new IllegalArgumentException("Variant name must contain 1 to 80 characters");
        }

        if (!validId(id)) {
            throw new IllegalArgumentException("Variant requires a namespaced ID");
        }

        if (!Double.isFinite(weight) || weight < 0 || weight > 1_000_000) {
            throw new IllegalArgumentException("Variant weight must be between 0 and 1000000");
        }
    }

    public static boolean validId(String id) {

        return id != null && id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+");
    }

    @Override
    public int compareTo(RegionVariant other) {

        return id.compareTo(other.id);
    }
}
