package com.whichonespink.rtg.config;

import java.io.IOException;
import java.util.Objects;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Immutable generation choices; world layout and colours are intentionally separate.
 */
public record GenerationPolicies(boolean suppressAzaleaTreeGen, boolean suppressAzaleaMarker,
                                 FeaturePolicies features, StructurePolicies structures, ExposurePolicies exposure,
                                 boolean protectSurfaceFromRavines, DecorationRegionSettings regionalDecoration) {

    public GenerationPolicies(boolean tree, boolean marker, FeaturePolicies features,
                              StructurePolicies structures, ExposurePolicies exposure, boolean ravines) {

        this(tree, marker, features, structures, exposure, ravines, DecorationRegionSettings.defaults());
    }

    public GenerationPolicies {

        Objects.requireNonNull(features, "features");
        Objects.requireNonNull(structures, "structures");
        Objects.requireNonNull(exposure, "exposure");
        Objects.requireNonNull(regionalDecoration, "regionalDecoration");
    }

    public static GenerationPolicies fromDefaults(WorldgenSettings settings) {

        return new GenerationPolicies(settings.suppressAzaleaTreeGen(), settings.suppressAzaleaMarker(),
            settings.featurePolicies(), settings.structures(), settings.exposure(),
            settings.protectSurfaceFromRavines(), settings.regionalDecoration());
    }

    public static GenerationPolicies directorsCut() {

        return new GenerationPolicies(true, false,
            new FeaturePolicies(true, true, true, true, true, true, true, true),
            new StructurePolicies(true, false, true, true, true, true),
            new ExposurePolicies(true, true, true, true, true), true);
    }

    public static GenerationPolicies gameplayFriendly() {

        return new GenerationPolicies(false, false, FeaturePolicies.defaults(), StructurePolicies.defaults(),
            ExposurePolicies.defaults(), true);
    }

    public JsonObject toJson() {

        JsonObject root = new JsonObject();
        JsonObject structureValues = new JsonObject();
        JsonObject featureValues = new JsonObject();
        root.add("regional_decoration", regionalDecoration.toJson());
        root.add("structures", structureValues);
        root.add("features", featureValues);
        featureValues.addProperty("suppress_azalea_tree_gen", suppressAzaleaTreeGen);
        featureValues.addProperty("suppress_azalea_marker", suppressAzaleaMarker);
        featureValues.addProperty("protect_surface_from_ravines", protectSurfaceFromRavines);
        structureValues.addProperty("suppress_exposed_trail_ruins", structures.suppressExposedTrailRuins());
        structureValues.addProperty("suppress_trail_ruins_marker", structures.suppressTrailRuinsMarker());
        structureValues.addProperty("suppress_exposed_ruined_portals", structures.suppressExposedRuinedPortals());
        structureValues.addProperty("suppress_exposed_shipwrecks", structures.suppressExposedShipwrecks());
        structureValues.addProperty("suppress_exposed_ocean_ruins", structures.suppressExposedOceanRuins());
        structureValues.addProperty("suppress_exposed_mineshafts", structures.suppressExposedMineshafts());
        featureValues.addProperty("suppress_sand_disks", features.suppressSandDisks());
        featureValues.addProperty("suppress_clay_disks", features.suppressClayDisks());
        featureValues.addProperty("suppress_gravel_disks", features.suppressGravelDisks());
        featureValues.addProperty("suppress_non_ore_deposits", features.restrictStoneDeposits());
        featureValues.addProperty("protect_surface_from_carvers", features.protectSurfaceFromCarvers());
        featureValues.addProperty("suppress_initial_iceberg_snow", features.suppressInitialIcebergSnow());
        featureValues.addProperty("restrict_initial_jagged_peaks_snow", features.restrictInitialJaggedPeaksSnow());
        featureValues.addProperty("suppress_vanilla_icebergs", features.suppressVanillaIcebergs());
        featureValues.addProperty("suppress_exposed_water_springs", exposure.suppressWaterSprings());
        featureValues.addProperty("suppress_exposed_lava_springs", exposure.suppressLavaSprings());
        featureValues.addProperty("suppress_exposed_lava_lakes", exposure.suppressLavaLakes());
        featureValues.addProperty("suppress_exposed_sulfur_springs", exposure.suppressSulfurSprings());
        featureValues.addProperty("suppress_sulfur_springs_marker", exposure.suppressSulfurMarker());
        return root;
    }

    public static GenerationPolicies fromJson(JsonObject root) throws IOException {

        GenerationPolicies fallback = gameplayFriendly();
        JsonObject structures = section(root, "structures");
        JsonObject features = section(root, "features");
        return new GenerationPolicies(
            bool(features, "suppress_azalea_tree_gen", fallback.suppressAzaleaTreeGen()),
            bool(features, "suppress_azalea_marker", fallback.suppressAzaleaMarker()),
            new FeaturePolicies(
                bool(features, "suppress_sand_disks", fallback.features().suppressSandDisks()),
                bool(features, "suppress_clay_disks", fallback.features().suppressClayDisks()),
                bool(features, "suppress_gravel_disks", fallback.features().suppressGravelDisks()),
                bool(features, "suppress_non_ore_deposits", fallback.features().restrictStoneDeposits()),
                bool(features, "protect_surface_from_carvers", fallback.features().protectSurfaceFromCarvers()),
                bool(features, "suppress_initial_iceberg_snow", fallback.features().suppressInitialIcebergSnow()),
                bool(features, "restrict_initial_jagged_peaks_snow",
                    fallback.features().restrictInitialJaggedPeaksSnow()),
                bool(features, "suppress_vanilla_icebergs", fallback.features().suppressVanillaIcebergs())),
            new StructurePolicies(
                bool(structures, "suppress_exposed_trail_ruins", fallback.structures().suppressExposedTrailRuins()),
                bool(structures, "suppress_trail_ruins_marker", fallback.structures().suppressTrailRuinsMarker()),
                bool(structures, "suppress_exposed_ruined_portals",
                    fallback.structures().suppressExposedRuinedPortals()),
                bool(structures, "suppress_exposed_shipwrecks", fallback.structures().suppressExposedShipwrecks()),
                bool(structures, "suppress_exposed_ocean_ruins", fallback.structures().suppressExposedOceanRuins()),
                bool(structures, "suppress_exposed_mineshafts", fallback.structures().suppressExposedMineshafts())),
            new ExposurePolicies(
                bool(features, "suppress_exposed_water_springs", fallback.exposure().suppressWaterSprings()),
                bool(features, "suppress_exposed_lava_springs", fallback.exposure().suppressLavaSprings()),
                bool(features, "suppress_exposed_lava_lakes", fallback.exposure().suppressLavaLakes()),
                bool(features, "suppress_exposed_sulfur_springs", fallback.exposure().suppressSulfurSprings()),
                bool(features, "suppress_sulfur_springs_marker", fallback.exposure().suppressSulfurMarker())),
            bool(features, "protect_surface_from_ravines", fallback.protectSurfaceFromRavines()),
            DecorationRegionSettings.fromJson(section(root, "regional_decoration")));
    }

    private static JsonObject section(JsonObject root, String name) throws IOException {

        JsonElement value = root.get(name);
        if (value == null) {
            return new JsonObject();
        }

        if (!value.isJsonObject()) {
            throw new IOException("Expected an object for " + name);
        }

        return value.getAsJsonObject();
    }

    private static boolean bool(JsonObject values, String name, boolean fallback) throws IOException {

        JsonElement value = values.get(name);
        if (value == null) {
            return fallback;
        }

        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IOException("Expected true or false for " + name);
        }

        return value.getAsBoolean();
    }
}
