package com.whichonespink.rtg.workbench.editor.terrain;

import com.whichonespink.rtg.generation.settings.GenerationSettings;
import com.whichonespink.rtg.generation.settings.WorldLayoutSettings;

/**
 * Maps terrain settings to the controls used by the Workbench editor and terrain preview.
 *
 * <p>It supplies mode-specific control order, labels, ranges, display units and immutable setting
 * updates. Numeric indexes belong to the UI mapping rather than the saved settings format.</p>
 *
 * <p>Conversions such as the river-spacing preset translate displayed controls into world settings.
 * Terrain construction and noise evaluation remain in RTG's generation code.</p>
 */
public final class WorkbenchTerrainControls {

    private WorkbenchTerrainControls() {

    }

    public static double value(GenerationSettings settings, int index) {

        return switch (index) {
            case 0 -> settings.elevation();
            case 1 -> settings.factor();
            case 2 -> settings.jaggedness();
            case 3 -> settings.hills().strength();
            case 4 -> settings.hills().scale();
            case 5 -> settings.hills().height();
            case 6 -> settings.hills().relief();
            case 7 -> settings.hills().inlandFull();
            case 8 -> settings.hills().coastSmoothing();
            case 9 -> settings.hills().coastElevation();
            case 10 -> settings.coast().oceanFloor();
            case 11 -> settings.coast().shelfHeight();
            case 12 -> settings.coast().oceanAt();
            case 13 -> settings.coast().landAt();
            case 14 -> settings.profile().plainsHeight();
            case 15 -> settings.profile().plainsRelief();
            case 16 -> settings.profile().mountainHeight();
            case 17 -> settings.profile().mountainRelief();
            case 18 -> settings.profile().scale();
            default -> throw new ArrayIndexOutOfBoundsException(index);
        };
    }

    public static GenerationSettings edit(GenerationSettings settings, int index, double value) {

        return switch (index) {
            case 0 -> settings.withElevation(value);
            case 1 -> settings.withFactor(value);
            case 2 -> settings.withJaggedness(value);
            case 3 -> settings.withHills(settings.hills().withStrength(value));
            case 4 -> settings.withHills(settings.hills().withScale(value));
            case 5 -> settings.withHills(settings.hills().withHeight(value));
            case 6 -> settings.withHills(settings.hills().withRelief(value));
            case 7 -> settings.withHills(settings.hills().withInlandFull(value));
            case 8 -> settings.withHills(settings.hills().withCoastSmoothing(value));
            case 9 -> settings.withHills(settings.hills().withCoastElevation(value));
            case 10 -> settings.withCoast(settings.coast().withOceanFloor(value));
            case 11 -> settings.withCoast(settings.coast().withShelfHeight(value));
            case 12 -> settings.withCoast(settings.coast().withOceanAt(value));
            case 13 -> settings.withCoast(settings.coast().withLandAt(value));
            case 14 -> settings.withProfile(settings.profile().withPlainsHeight(value));
            case 15 -> settings.withProfile(settings.profile().withPlainsRelief(value));
            case 16 -> settings.withProfile(settings.profile().withMountainHeight(value));
            case 17 -> settings.withProfile(settings.profile().withMountainRelief(value));
            case 18 -> settings.withProfile(settings.profile().withScale(value));
            default -> settings;
        };
    }

    private static GenerationSettings.Range range(int index) {

        return switch (index) {
            case 0 -> GenerationSettings.ELEVATION;
            case 1 -> GenerationSettings.FACTOR;
            case 2 -> GenerationSettings.JAGGEDNESS;
            case 3 -> GenerationSettings.Hills.STRENGTH;
            case 4 -> GenerationSettings.Hills.SCALE;
            case 5 -> GenerationSettings.Hills.HEIGHT;
            case 6 -> GenerationSettings.Hills.RELIEF;
            case 7 -> GenerationSettings.Hills.INLAND_FULL;
            case 8 -> GenerationSettings.Hills.COAST_SMOOTHING;
            case 9 -> GenerationSettings.Hills.COAST_ELEVATION;
            case 10 -> GenerationSettings.CoastSettings.OCEAN_FLOOR;
            case 11 -> GenerationSettings.CoastSettings.SHELF_HEIGHT;
            case 12 -> GenerationSettings.CoastSettings.OCEAN_AT;
            case 13 -> GenerationSettings.CoastSettings.LAND_AT;
            case 14 -> GenerationSettings.Profiles.PLAINS_HEIGHT;
            case 15 -> GenerationSettings.Profiles.PLAINS_RELIEF;
            case 16 -> GenerationSettings.Profiles.MOUNTAIN_HEIGHT;
            case 17 -> GenerationSettings.Profiles.MOUNTAIN_RELIEF;
            case 18 -> GenerationSettings.Profiles.SCALE;
            default -> throw new ArrayIndexOutOfBoundsException(index);
        };
    }

    public static double minimum(int index) {

        return range(index).minimum();
    }

    public static double maximum(int index) {

        return range(index).maximum();
    }

    public static WorldLayoutSettings riverSpacingPreset(WorldLayoutSettings settings) {

        return settings.withRiverSpread(10 * Math.log(1.6) / Math.log(2));
    }

    public static int controlCount(GenerationSettings tuning) {

        if (tuning.profiles()) {
            return 12;
        }
        else if (tuning.customTerrain()) {
            return 7;
        }
        else {
            return 10;
        }
    }

    public static int controlIndex(GenerationSettings tuning, int position) {

        return tuning.customTerrain() && position >= 3 ? position + 7 : position;
    }

    public static String label(int optionIndex) {

        return new String[]{"Global elevation", "Global density factor", "Global jaggedness", "Inland hills strength", "Hill breadth", "Hill centre height", "Hill relief", "Fully inland at", "Coastal smoothing", "Coastal lowlands", "Ocean floor height", "Ocean shelf height", "Ocean edge signal", "Full inland signal", "Plains height", "Plains relief", "Mountain base height", "Mountain relief", "Region noise scale"}[optionIndex];
    }

    public static String unit(int i) {

        if (i == 0 || i == 7 || (i == 12 || i == 13)) {
            return " offset";
        }
        else if (i == 5 || i == 6 || i == 10 || i == 11 || (i >= 14 && i <= 17)) {
            return " blocks";
        }
        else {
            return "x";
        }
    }

    public static String help(int i) {

        return new String[]{
            "Global control: affects oceans too. Leave at zero for the coast-preserving experiment.",
            "Global density response: leave at one for the coast-preserving experiment.",
            "Global jaggedness: leave at one for the coast-preserving experiment.",
            "Zero disables the inland experiment; one fully replaces the inland shape where the mask reaches one.",
            "Larger values make broader rolling hills. Does not move the coastal mask.",
            "Nominal centre height of the hill field, not an exact surface height or maximum Y.",
            "Amplitude of broad hill noise in blocks, not a guaranteed elevation range.",
            "Continentalness where the smooth inland transition reaches full strength. Begins at zero; not distance from water.",
            "Extends fine-detail smoothing into coastal land without extending inland height changes. Zero restores the previous transition. Requires inland hills strength above zero.",
            "Blends coastal elevations toward a gentle sea-to-inland rise. Zero keeps the previous coast. May move shores; does not change fully inland hills. Requires inland hills strength above zero.",
            "Nominal deep ocean floor Y. Native density detail means actual heights vary.",
            "Nominal seabed Y at the ocean edge before the blend into inland terrain.",
            "Continentalness where the ocean profile starts blending into land. Not distance from water.",
            "Continentalness where the base inland terrain reaches full influence. Larger values broaden the transition.",
            "Nominal lowland height. Actual ground includes native density detail.",
            "Broad lowland undulation in blocks; small values give quieter plains.",
            "Nominal base of the rugged mountain profile, before ridge relief.",
            "Height added by the broad ridge field, not extra random block noise.",
            "Scale of the shared erosion-derived region signal. Lower values produce larger regions."
        }[i];
    }
}
