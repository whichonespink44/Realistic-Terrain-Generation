package com.whichonespink.rtg.workbench.editor.surface;

import java.util.List;
import java.util.Locale;

import com.whichonespink.rtg.surface.rock.RockSurfaceSettings;

/**
 * Describes the Workbench controls for rock-surface settings.
 *
 * <p>Labels, help text, display conversions and material roles live here rather than in the runtime
 * settings class. Control indexes identify UI rows, while RockSurfaceSettings retains the actual
 * surface values used during generation.</p>
 */
final class WorkbenchRockSurfaceControls {

    private static final List<String> MATERIAL_ROLES = List.of("Shadow base", "Shadow mix", "Gentle-slope mix", "Remaining-surface mix 1", "Remaining-surface mix 2", "Layered bedrock", "Pale seam", "Dark seam", "Hollow top", "Hollow filler");

    private static final String[] LABELS = {
        "Shadow cutoff", "Shadow mix amount", "Gentle-slope mix amount", "Remaining-surface mix 1 amount",
        "Shadow mix patch scale", "Gentle-slope patch scale", "Remaining-surface mix 1 patch scale",
        "Minimum altitude", "Paint depth", "Remaining-surface mix 2 amount", "Remaining-surface mix 2 patch scale",
        "Minimum steepness", "Transition softness", "Pattern scale", "Rock treatment mode", "Layer spacing",
        "Layer undulation", "Seam weathering", "Green hollow amount", "Pale seam width", "Cobble preferred slope",
        "Cobble slope spread", "Tuff preferred slope", "Tuff slope spread", "Cyan preferred slope",
        "Cyan slope spread", "Slope transition variation", "Rock patch scale", "Background andesite amount",
        "Background tuff amount", "Background tuff patch scale", "Snowfield coverage bias",
        "Snowfield maximum local slope", "Snowfield shelter influence", "Snowfield patch scale"
    };

    private WorkbenchRockSurfaceControls() {

    }

    static String controlLabel(RockSurfaceSettings settings, int index) {

        if (settings.screeCover() && index == 32) {
            return "Scree maximum slope";
        }

        if (settings.hillsideCover()) {
            return switch (index) {
                case 0 -> "Sheltered material cutoff";
                case 11 -> "Sheltered material minimum slope";
                case 31 -> "Turf coverage bias";
                case 32 -> "Cover maximum slope";
                case 33 -> "Shelter influence";
                case 34 -> "Cover patch scale";
                default -> label(index);
            };
        }

        return label(index);
    }

    static String controlHelp(RockSurfaceSettings settings, int index) {

        if (settings.screeCover() && index == 32) {
            return "Steeper ribs expose rock. Coherent noise softens the scree edge.";
        }

        if (settings.hillsideCover()) {
            return switch (index) {
                case 0 -> "Higher values restrict the sheltered material to deeper folds.";
                case 11 -> "Minimum local angle for the sheltered surface material.";
                case 31 -> "Higher values extend turf across broader or more exposed slopes.";
                case 32 -> "Steeper ground shows the rock palette.";
                case 33 -> "Influence of nearby high ground on surface cover.";
                case 34 -> "Size of coherent variations in the cover edge.";
                default -> help(index);
            };
        }

        return help(index);
    }

    static String label(int optionIndex) {

        return LABELS[optionIndex];
    }

    static String display(int i, double value) {

        if ((i == 11 || i == 32 || i >= 20 && i <= 26)) {
            return String.format(Locale.ROOT, "%.1f degrees", value);
        }
        else if (i == 13) {
            return String.format(Locale.ROOT, "%.2fx", value);
        }
        else if ((i >= 4 && i <= 6 || i == 10)) {
            return (1 << (int) Math.round(value)) + " blocks (nominal)";
        }
        else if ((i == 7 || i == 8)) {
            return Integer.toString((int) Math.round(value));
        }
        else {
            return String.format(Locale.ROOT, "%.2f", value);
        }
    }

    static String help(int i) {

        return switch (i) {
            case 31 ->
                "Higher values expand connected snowfields. Only used by Snowfields + rock; not a coverage percentage.";
            case 32 -> "Local slopes above this angle remain rock even inside a broader snowfield.";
            case 33 ->
                "Strength of broad hollow accumulation and exposed-crest suppression. Uses twenty nominal-height samples per active chunk/rule.";
            case 34 -> "Scale of coherent snow-edge variation; larger values form broader patterns.";
            case 20, 22, 24 ->
                "Face angle with strongest preference for this material. Background stone and andesite remain eligible.";
            case 21, 23, 25 ->
                "Degrees either side of the preferred slope over which suitability fades smoothly to zero.";
            case 26 -> "Small coherent variation in the slope used for blending, in degrees. Does not change terrain.";
            case 27 -> "Larger values make broader coherent material patches.";
            case 29 ->
                "Independent middle-slope-material patches within background stone/andesite only. Zero preserves the original slope distribution. Not an exact coverage percentage.";
            case 30 ->
                "Scale of independent background patches; does not widen slope ranges or outline other materials.";
            case 28 -> "Andesite share within the background rock mix; not an exact world coverage percentage.";
            case 14 ->
                "Original shading, layered rock, slope blend, snowfields, hillside turf, scree or sheltered woodland. Old drafts preserve their selected treatment.";
            case 15 ->
                "Nominal vertical distance between related rock bands, in blocks. Individual bands vary in thickness and position.";
            case 16 -> "Strength of irregular seam bending, in blocks. Two seeded noise scales bend tilted layers.";
            case 17 -> "Broken tuff and cyan seams, with sparse dark accents. Higher values widen weathered portions.";
            case 18 ->
                "Occasional green surfaces on gentle, broadly sheltered ground. Zero disables them. Does not change biome placement.";
            case 19 -> "Fraction of each layer period eligible for a pale seam; a separate mask breaks up its extent.";
            case 0 ->
                "Higher values reduce shadow coverage. Uses the selected minimum local slope and the original surface noise; the shadow mix shares this mask.";
            case 1 -> "The shadow mix replaces some shadow-base material. Zero uses only the shadow base.";
            case 2 ->
                "Gentle-slope patches below the selected local slope threshold. Zero disables them; one fills eligible surfaces.";
            case 3 -> "First mix in remaining surface, after shadows and the gentle-slope mix. Zero disables it.";
            case 4, 5, 6, 10 ->
                "Noise wavelength in power-of-two steps; larger values form broader patches. This is not an exact patch diameter.";
            case 7 -> "Surface mix begins at this height in eligible biomes, including explicit biome overrides.";
            case 11 -> "Minimum face angle in degrees for shading. Changing amount does not change this slope gate.";
            case 12 ->
                "Noise range over which the shading edge uses the shadow-mix material before reaching the core palette. Zero preserves the original hard transition; no random holes are added.";
            case 13 ->
                "Scales the main shading pattern. 1x preserves the original surface noise; larger values make broader regions.";
            case 9 ->
                "Second mix in remaining surface on both slopes and flatter surfaces. Zero disables them; one fills eligible ground.";
            default ->
                "Maximum replacement depth. The gentle-slope mix is limited to the supported top block; no boulders are added.";
        };
    }

    static int[] controls(int mode) {

        return switch (mode) {
            case 6 -> new int[]{0, 32, 33, 34, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 7, 8};
            case 5 -> new int[]{31, 32, 33, 34, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 7, 8};
            case 4 -> new int[]{31, 32, 33, 34, 0, 11, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 7, 8};
            case 3 -> new int[]{31, 32, 33, 34, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 7, 8};
            case 2 -> new int[]{20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 18, 7, 8};
            case 1 -> new int[]{15, 16, 17, 18, 19, 7, 8};
            default -> new int[]{11, 12, 13, 1, 4, 2, 5, 3, 6, 9, 10, 7, 8};
        };
    }

    static String materialLabel(int mode, int slot) {

        if (mode == 0) {
            return MATERIAL_ROLES.get(slot);
        }

        return switch (slot) {
            case 0 -> mode >= 2 ? "Steep-face material" : "Dark weathering";
            case 1 -> mode >= 2 ? "Middle-slope material" : "Weathered seam";
            case 3 -> "Broken rock";
            case 4 -> mode >= 2 ? "Background mix" : "Secondary band";
            case 5 -> "Background bedrock";
            case 8 -> switch (mode) {
                case 4, 5, 6 -> "Hillside turf";
                case 3 -> "Snowfield top";
                default -> "Hollow top";
            };
            case 9 -> switch (mode) {
                case 6 -> "Sheltered woodland soil";
                case 5 -> "Scree surface";
                case 4 -> "Sheltered surface";
                case 3 -> "Snowfield filler";
                default -> "Hollow filler";
            };
            default -> MATERIAL_ROLES.get(slot);
        };
    }

    static String treatmentLabel(RockSurfaceSettings settings) {

        return switch (settings.integer(14)) {
            case 1 -> "Layered";
            case 2 -> "Slope blend";
            case 3 -> "Snowfields + rock";
            case 6 -> "Sheltered woodland floor";
            case 5 -> "Scree + grassy passes";
            case 4 -> "Hillside turf + rock";
            default -> "Original shading";
        };
    }
}
