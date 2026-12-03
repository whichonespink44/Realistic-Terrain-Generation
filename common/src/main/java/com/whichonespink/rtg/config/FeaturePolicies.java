package com.whichonespink.rtg.config;

/**
 * Groups native feature, deposit, carver and initial-snow controls from worldgen.json5.
 * The individual generation hooks consume these switches, so this record doesn't perform placement
 * or exposure checks itself.
 *
 * <p>The restoration lookup covers only the named disk and iceberg features. It allows them past
 * recipe suppression when their switch is disabled. Deposit restrictions, carver protection and
 * initial-snow rules are handled separately by their own hooks.
 */
public record FeaturePolicies(boolean suppressSandDisks, boolean suppressClayDisks, boolean suppressGravelDisks,
                              boolean restrictStoneDeposits, boolean protectSurfaceFromCarvers,
                              boolean suppressInitialIcebergSnow, boolean restrictInitialJaggedPeaksSnow,
                              boolean suppressVanillaIcebergs) {

    public static FeaturePolicies defaults() {

        return new FeaturePolicies(true, true, true, true, false, true, true, true);
    }

    public static FeaturePolicies read(ConfigValues values) {

        return new FeaturePolicies(values.bool("suppress_sand_disks", true), values.bool("suppress_clay_disks", true),
            values.bool("suppress_gravel_disks", true), values.bool("suppress_non_ore_deposits", true),
            values.bool("protect_surface_from_carvers", false), values.bool("suppress_initial_iceberg_snow", true),
            values.bool("restrict_initial_jagged_peaks_snow", true), values.bool("suppress_vanilla_icebergs", true));
    }

    public boolean restores(String feature) {

        return switch (feature) {
            case "minecraft:disk_sand" -> !suppressSandDisks;
            case "minecraft:disk_clay" -> !suppressClayDisks;
            case "minecraft:disk_gravel" -> !suppressGravelDisks;
            case "minecraft:iceberg_packed", "minecraft:iceberg_blue", "minecraft:blue_ice" -> !suppressVanillaIcebergs;
            default -> false;
        };
    }
}
