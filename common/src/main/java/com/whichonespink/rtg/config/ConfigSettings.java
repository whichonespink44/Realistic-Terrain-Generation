package com.whichonespink.rtg.config;

import java.util.List;

import com.google.gson.JsonPrimitive;

/**
 * Lists the scalar settings shared by the config screens and editing session.
 *
 * <p>Each descriptor supplies its file path, category, reset value, numeric bounds and any inverted display
 * meaning. Colours and biome exclusions use their own editing controls and aren't part of this catalogue.
 */
public final class ConfigSettings {

    public static final List<ConfigSetting> ALL = List.of(
        new ConfigSetting("worldgen", "world", "world_creation.biome_region_size", false, new JsonPrimitive(1.0), 0.5,
            2),
        new ConfigSetting("worldgen", "world", "world_creation.continental_size", false, new JsonPrimitive(1.0), 0.5,
            2),
        new ConfigSetting("worldgen", "world", "world_creation.land_ocean_balance", false, new JsonPrimitive(0.0), -1,
            1),
        new ConfigSetting("worldgen", "world", "world_creation.river_spacing", false, new JsonPrimitive(1.0), 0.5, 2),
        new ConfigSetting("worldgen", "world", "world_creation.underground_rivers", false, new JsonPrimitive(true), 0,
            0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_exposed_trail_ruins", true,
            new JsonPrimitive(false), 0, 0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_trail_ruins_marker", true,
            new JsonPrimitive(false), 0, 0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_exposed_ruined_portals", true,
            new JsonPrimitive(false), 0, 0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_exposed_shipwrecks", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_exposed_ocean_ruins", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "structures.suppress_exposed_mineshafts", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_exposed_water_springs", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_exposed_lava_springs", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_exposed_lava_lakes", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_exposed_sulfur_springs", true,
            new JsonPrimitive(false), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_sulfur_springs_marker", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_azalea_tree_gen", true, new JsonPrimitive(false),
            0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_azalea_marker", true, new JsonPrimitive(false),
            0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_sand_disks", true, new JsonPrimitive(true), 0,
            0),
        new ConfigSetting("worldgen", "generation", "features.suppress_clay_disks", true, new JsonPrimitive(true), 0,
            0),
        new ConfigSetting("worldgen", "generation", "features.suppress_gravel_disks", true, new JsonPrimitive(true), 0,
            0),
        new ConfigSetting("worldgen", "generation", "features.suppress_non_ore_deposits", true, new JsonPrimitive(true),
            0, 0),
        new ConfigSetting("worldgen", "generation", "features.protect_surface_from_carvers", false,
            new JsonPrimitive(false), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_initial_iceberg_snow", true,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.restrict_initial_jagged_peaks_snow", false,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("worldgen", "generation", "features.suppress_vanilla_icebergs", true, new JsonPrimitive(true),
            0, 0),
        new ConfigSetting("worldgen", "generation", "features.protect_surface_from_ravines", false,
            new JsonPrimitive(true), 0, 0),
        new ConfigSetting("client", "client", "snowLayerSmoothLightingFix", false, new JsonPrimitive(true), 0, 0),
        new ConfigSetting("client", "client", "embedScreenshotDebugData", false, new JsonPrimitive(false), 0, 0));

    private ConfigSettings() {

    }
}
