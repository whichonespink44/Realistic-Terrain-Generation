package com.whichonespink.rtg.decoration.feature.boulder;

/**
 * Stores the ordinary boulder chance and retained dimension fields.
 *
 * <p>chance is the denominator of the one-in-chance draw in Boulders, not a percentage. Zero is normalized
 * to ten, and other values must lie from one through 100.
 *
 * <p>Height and width ranges remain validated and serialized through PatchSettings. Ordinary boulders
 * use BoulderShape's fixed algorithm rather than these dimensions. Slab and submerged boulders have
 * their own settings and geometry paths.
 */
public record BoulderSettings(int minHeight, int maxHeight, int minWidth, int maxWidth, int chance) {

    public BoulderSettings {

        if (chance == 0) {
            chance = 10;
        }
        if (chance < 1 || chance > 100) {
            throw new IllegalArgumentException("Invalid boulder chance");
        }
        if (minWidth < 3 || maxWidth < minWidth || maxWidth > 8) {
            throw new IllegalArgumentException("Invalid boulder width");
        }
        if (minHeight < 1 || maxHeight < minHeight || maxHeight > 8) {
            throw new IllegalArgumentException("Invalid boulder height");
        }
    }
}
