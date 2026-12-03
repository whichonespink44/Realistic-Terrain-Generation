package com.whichonespink.rtg.surface.rock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Holds validated rock-treatment controls, replacement materials and eligible ground IDs.
 * Named accessors describe the controls used by surface-rule assembly and painting.
 *
 * <p>The ordered values list is the saved representation, so its positions remain significant even when
 * callers use named methods. Recognised older list lengths are extended with defaults, and older five-material
 * palettes gain the additional slots. Updates copy the data and return a new settings value.
 *
 * <p>Noise amounts act as selection thresholds rather than exact area percentages. The shadowOnly flag remains in
 * the saved representation but isn't consulted by the current painters.
 */
public record RockSurfaceSettings(boolean enabled, List<Double> values, boolean shadowOnly, List<String> materials,
                                  List<String> ground, RegionalRockPalettes regional, MountainSnowCover snowCover) {

    public static final List<String> DEFAULT_MATERIALS = List.of("minecraft:cyan_terracotta", "minecraft:tuff",
        "minecraft:gravel", "minecraft:cobblestone", "minecraft:andesite", "minecraft:stone", "minecraft:calcite",
        "minecraft:deepslate", "minecraft:grass_block", "minecraft:dirt");
    private static final double[] DEFAULTS = {-.35, .30, .12, .12, 5, 4, 4, 80, 6, .42, 5, 45, 0, 1, 0, 22, 5, .35, .3, .035, 22, 20, 48, 22, 73, 16, 4, 1, .4, 0, 1.5, .65, 55, 1, 4},
        MIN = {-1, 0, 0, 0, 3, 3, 3, -64, 1, 0, 3, 0, 0, .25, 0, 8, 0, 0, 0, 0, 0, 1, 0, 1, 0, 1, 0, .25, 0, 0, .25, -1, 15, 0, 1}, MAX = {1, 1, 1, 1, 7, 7, 7, 320, 6, 1, 7, 85, 1, 4, 6, 64, 64, 1, 1, .15, 89, 45, 89, 45, 89, 45, 15, 4, 1, 1, 4, 2, 80, 3, 12};
    private static final String[] CONTROL_IDS = {
        "shadow_cutoff", "shadow_mix_amount", "gentle_slope_mix_amount", "remaining_mix_1_amount",
        "shadow_mix_patch_scale", "gentle_slope_patch_scale", "remaining_mix_1_patch_scale", "minimum_altitude",
        "paint_depth", "remaining_mix_2_amount", "remaining_mix_2_patch_scale", "minimum_slope",
        "transition_softness", "pattern_scale", "treatment_mode", "layer_spacing", "layer_undulation",
        "seam_weathering", "green_hollow_amount", "pale_seam_width", "broken_rock_preferred_slope",
        "broken_rock_slope_spread", "middle_slope_preferred_slope", "middle_slope_spread",
        "steep_face_preferred_slope", "steep_face_spread", "slope_transition_variation", "rock_patch_scale",
        "background_mix_amount", "background_patch_amount", "background_patch_scale", "cover_bias",
        "cover_maximum_slope", "cover_shelter_influence", "cover_patch_scale"
    };
    public static final int COUNT = DEFAULTS.length;

    public RockSurfaceSettings {

        ground = ground == null ? List.of("minecraft:stone") : List.copyOf(new LinkedHashSet<>(ground));
        for (var id : ground) {
            net.minecraft.resources.Identifier.parse(id);
        }

        materials = materials == null ? DEFAULT_MATERIALS : List.copyOf(materials);
        if (materials.size() == 5) {
            var migrated = new ArrayList<>(materials);
            migrated.addAll(DEFAULT_MATERIALS.subList(5, 10));
            materials = List.copyOf(migrated);
        }

        if (materials.size() != 10) {
            throw new IllegalArgumentException("Surface-shading material count mismatch");
        }

        for (var id : materials) {
            net.minecraft.resources.Identifier.parse(id);
        }

        if (values == null) {
            values = Arrays.stream(DEFAULTS).boxed().toList();
        }

        // Preserve every existing setting. Append the andesite controls missing from nine-value saves.
        if (values.size() == 9) {
            var migrated = new ArrayList<>(values);
            migrated.add(DEFAULTS[9]);
            migrated.add(DEFAULTS[10]);
            values = migrated;
        }

        if (values.size() == 11) {
            var migrated = new ArrayList<>(values);
            for (int i = 11; i < COUNT; i++) {
                migrated.add(DEFAULTS[i]);
            }

            values = migrated;
        }

        if (values.size() == 14) {
            var migrated = new ArrayList<>(values);
            for (int i = 14; i < COUNT; i++) {
                migrated.add(DEFAULTS[i]);
            }

            values = migrated;
        }

        if (values.size() == 20) {
            var migrated = new ArrayList<>(values);
            for (int i = 20; i < COUNT; i++) {
                migrated.add(DEFAULTS[i]);
            }

            values = migrated;
        }

        if (values.size() == 29) {
            var migrated = new ArrayList<>(values);
            for (int i = 29; i < COUNT; i++) {
                migrated.add(DEFAULTS[i]);
            }

            values = migrated;
        }

        if (values.size() == 31) {
            var migrated = new ArrayList<>(values);
            for (int i = 31; i < COUNT; i++) {
                migrated.add(DEFAULTS[i]);
            }

            values = migrated;
        }

        values = List.copyOf(values);
        if (values.size() != COUNT) {
            throw new IllegalArgumentException("Mountain control count mismatch");
        }

        for (int i = 0; i < COUNT; i++) {
            if (!Double.isFinite(values.get(i)) || values.get(i) < MIN[i] || values.get(i) > MAX[i]) {
                throw new IllegalArgumentException("Invalid rock surface control: " + CONTROL_IDS[i]);
            }
        }
    }

    public RockSurfaceSettings(boolean enabled, List<Double> values, boolean shadowOnly, List<String> materials,
                               List<String> ground) {

        this(enabled, values, shadowOnly, materials, ground, null);
    }

    public RockSurfaceSettings(boolean enabled, List<Double> values, boolean shadowOnly, List<String> materials,
                               List<String> ground, RegionalRockPalettes regional) {

        this(enabled, values, shadowOnly, materials, ground, regional, null);
    }

    public boolean snowCoverEnabled() {

        return snowCover != null && snowCover.enabled() && treatmentIndex() == 2;
    }

    public RockSurfaceSettings withSnowCover(MountainSnowCover value) {

        return new RockSurfaceSettings(enabled, values, shadowOnly, materials, ground, regional, value);
    }

    public boolean regionalEnabled() {

        return regional != null && regional.enabled() && treatmentValue() >= 1.5;
    }

    public RockSurfaceSettings withRegional(RegionalRockPalettes value) {

        return new RockSurfaceSettings(enabled, values, shadowOnly, materials, ground, value, snowCover);
    }

    public RockSurfaceSettings(boolean enabled, List<Double> values, boolean shadowOnly, List<String> materials) {

        this(enabled, values, shadowOnly, materials, null);
    }

    public RockSurfaceSettings ground(List<String> blocks) {

        return new RockSurfaceSettings(enabled, values, shadowOnly, materials, blocks, regional, snowCover);
    }

    public RockSurfaceSettings(boolean enabled, List<Double> values) {

        this(enabled, values, false, null);
    }

    public RockSurfaceSettings(boolean enabled, List<Double> values, boolean shadowOnly) {

        this(enabled, values, shadowOnly, null);
    }

    public String material(int slot) {

        return materials.get(slot);
    }

    public RockSurfaceSettings material(int slot, String id) {

        var copy = new ArrayList<>(materials);
        copy.set(slot, id);
        return new RockSurfaceSettings(enabled, values, shadowOnly, copy, ground, regional, snowCover);
    }

    public RockSurfaceSettings shadowOnly(boolean value) {

        return new RockSurfaceSettings(enabled, values, value, materials, ground, regional, snowCover);
    }

    public static RockSurfaceSettings defaults() {

        return new RockSurfaceSettings(true, null);
    }

    public RockSurfaceSettings enabled(boolean value) {

        return new RockSurfaceSettings(value, values, shadowOnly, materials, ground, regional, snowCover);
    }

    public boolean hillsideCover() {

        return treatmentValue() >= 3.5;
    }

    public boolean screeCover() {

        return treatmentIndex() == 5;
    }

    public boolean woodlandFloor() {

        return treatmentIndex() == 6;
    }

    public double shadowCutoff() {

        return v(0);
    }

    public double shadowMixAmount() {

        return v(1);
    }

    public double gentleSlopeMixAmount() {

        return v(2);
    }

    public double remainingMixOneAmount() {

        return v(3);
    }

    public int shadowMixScaleExponent() {

        return integer(4);
    }

    public int gentleSlopeScaleExponent() {

        return integer(5);
    }

    public int remainingMixOneScaleExponent() {

        return integer(6);
    }

    public int minimumAltitude() {

        return integer(7);
    }

    public int paintDepth() {

        return integer(8);
    }

    public double remainingMixTwoAmount() {

        return v(9);
    }

    public int remainingMixTwoScaleExponent() {

        return integer(10);
    }

    public double minimumSlopeDegrees() {

        return v(11);
    }

    public double transitionSoftness() {

        return v(12);
    }

    public double patternScale() {

        return v(13);
    }

    public double treatmentValue() {

        return v(14);
    }

    public double layerSpacing() {

        return v(15);
    }

    public double layerUndulation() {

        return v(16);
    }

    public double seamWeathering() {

        return v(17);
    }

    public double greenHollowAmount() {

        return v(18);
    }

    public double paleSeamWidth() {

        return v(19);
    }

    public double brokenRockPreferredSlopeDegrees() {

        return v(20);
    }

    public double brokenRockSlopeSpreadDegrees() {

        return v(21);
    }

    public double middleMaterialPreferredSlopeDegrees() {

        return v(22);
    }

    public double middleMaterialSlopeSpreadDegrees() {

        return v(23);
    }

    public double steepMaterialPreferredSlopeDegrees() {

        return v(24);
    }

    public double steepMaterialSlopeSpreadDegrees() {

        return v(25);
    }

    public double slopeVariationDegrees() {

        return v(26);
    }

    public double rockPatchScale() {

        return v(27);
    }

    public double backgroundMixAmount() {

        return v(28);
    }

    public double backgroundPatchAmount() {

        return v(29);
    }

    public double backgroundPatchScale() {

        return v(30);
    }

    public double coverBias() {

        return v(31);
    }

    public double coverMaximumSlopeDegrees() {

        return v(32);
    }

    public double coverShelterInfluence() {

        return v(33);
    }

    public double coverPatchScale() {

        return v(34);
    }

    public int treatmentIndex() {

        return integer(14);
    }

    public double v(int i) {

        return values.get(i);
    }

    public int integer(int i) {

        return (int) Math.round(v(i));
    }

    public RockSurfaceSettings with(int optionIndex, double value) {

        var a = new ArrayList<>(values);
        a.set(optionIndex,
            (optionIndex >= 4 && optionIndex <= 8 || optionIndex == 10) ? (double) Math.round(value) : value);
        return new RockSurfaceSettings(enabled, a, shadowOnly, materials, ground, regional, snowCover);
    }

    public static String controlId(int index) {

        return CONTROL_IDS[index];
    }

    public static double min(int i) {

        return MIN[i];
    }

    public static double max(int i) {

        return MAX[i];
    }
}
