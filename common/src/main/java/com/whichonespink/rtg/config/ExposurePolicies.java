package com.whichonespink.rtg.config;


/**
 * Groups the spring, lake and sulfur-marker switches read from worldgen.json5.
 * Generation protection uses these values to decide which exposure checks and surface markers apply.
 *
 * <p>The restoration lookup lets named native features bypass recipe suppression. Sulfur features
 * always pass that lookup so the separate buried-placement rules can preserve underground content.
 * A restoration result doesn't guarantee that a feature will pass later placement checks.
 */
public record ExposurePolicies(boolean suppressWaterSprings, boolean suppressLavaSprings, boolean suppressLavaLakes,
                               boolean suppressSulfurSprings, boolean suppressSulfurMarker) {

    public boolean restores(String feature) {

        return switch (feature) {

            // The scoped policy preserves underground content even when the surface treatment is suppressed.
            case "minecraft:rooted_sulfur_spring", "minecraft:sulfur_spring" -> true;
            case "minecraft:lake_lava_surface", "minecraft:lake_lava_underground" -> !suppressLavaLakes;
            case "minecraft:spring_water" -> !suppressWaterSprings;
            case "minecraft:spring_lava", "minecraft:spring_lava_frozen" -> !suppressLavaSprings;
            default -> false;
        };
    }

    public static ExposurePolicies defaults() {

        return new ExposurePolicies(true, true, true, false, true);
    }

    public static ExposurePolicies read(ConfigValues values) {

        return new ExposurePolicies(values.bool("suppress_exposed_water_springs", true),
            values.bool("suppress_exposed_lava_springs", true), values.bool("suppress_exposed_lava_lakes", true),
            values.bool("suppress_exposed_sulfur_springs", false), values.bool("suppress_sulfur_springs_marker", true));
    }
}
