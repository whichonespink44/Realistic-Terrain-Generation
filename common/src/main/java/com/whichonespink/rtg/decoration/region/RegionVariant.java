package com.whichonespink.rtg.decoration.region;

/**
 * A stable regional identity and its relative assignment frequency.
 */
public record RegionVariant(String id, double weight) implements Comparable<RegionVariant> {

    public RegionVariant {

        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) {
            throw new IllegalArgumentException("Variant requires a namespaced ID");
        }

        if (!Double.isFinite(weight) || weight < 0 || weight > 1_000_000) {
            throw new IllegalArgumentException("Variant weight must be between 0 and 1000000");
        }
    }

    @Override
    public int compareTo(RegionVariant other) {

        return id.compareTo(other.id);
    }
}
