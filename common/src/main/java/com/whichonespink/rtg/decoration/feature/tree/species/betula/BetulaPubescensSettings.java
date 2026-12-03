package com.whichonespink.rtg.decoration.feature.tree.species.betula;

/**
 * Stores the shape controls shared by TreeBetulaPubescens variants.
 * Foliage amount adjusts leaf coverage, branch frequency scales branch creation, taper length controls
 * the lower fringe on leafier forms, and lean amount controls the leaning forms' horizontal shifts.
 *
 * <p>These controls don't set overall tree height. TreeType supplies that separately. Values are
 * validated on construction, and the editing methods return new settings rather than changing an
 * existing tree variant.
 */
public record BetulaPubescensSettings(double foliageAmount, int taperLength, double branchFrequency, int leanAmount) {

    public BetulaPubescensSettings {

        if (!Double.isFinite(foliageAmount) || foliageAmount < 0 || foliageAmount > 2 || taperLength < 0 || taperLength > 8 || !Double.isFinite(branchFrequency) || branchFrequency < 0 || branchFrequency > 2 || leanAmount < 0 || leanAmount > 4) {
            throw new IllegalArgumentException("Invalid slender birch settings");
        }
    }

    public static BetulaPubescensSettings defaults() {

        return new BetulaPubescensSettings(1, 3, 1, 2);
    }

    public BetulaPubescensSettings foliageAmount(double value) {

        return new BetulaPubescensSettings(value, taperLength, branchFrequency, leanAmount);
    }

    public BetulaPubescensSettings taperLength(double value) {

        int rounded = (int) Math.round(value);
        return new BetulaPubescensSettings(foliageAmount, rounded, branchFrequency, leanAmount);
    }

    public BetulaPubescensSettings branchFrequency(double value) {

        return new BetulaPubescensSettings(foliageAmount, taperLength, value, leanAmount);
    }

    public BetulaPubescensSettings leanAmount(double value) {

        int rounded = (int) Math.round(value);
        return new BetulaPubescensSettings(foliageAmount, taperLength, branchFrequency, rounded);
    }

}
