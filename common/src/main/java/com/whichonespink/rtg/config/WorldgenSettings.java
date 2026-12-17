package com.whichonespink.rtg.config;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import com.whichonespink.rtg.PerformanceGuide;
import com.whichonespink.rtg.config.json5.Json5Document;

/**
 * Loads the server-side world-generation settings and groups their typed policy values.
 * WorldgenConfig publishes defaults; each RTG world captures its own generation policy.
 * World-creation defaults are separate from biome exclusions and generation restrictions.
 *
 * <p>The loader supplies the bundled JSON5 defaults and maintained help blocks, including the alias
 * for the former stone-deposit setting. ConfigValues collects warnings and substitutes invalid typed
 * values in memory without replacing the user's value.
 *
 * <p>This class reads settings. It doesn't rewrite generated chunks or apply editor drafts to an
 * already running world.
 */
public record WorldgenSettings(boolean suppressAzaleaTreeGen, boolean suppressAzaleaMarker,
                               CreationSettings worldCreation, BiomeExclusions biomeExclusions,
                               FeaturePolicies featurePolicies, StructurePolicies structures,
                               ExposurePolicies exposure, boolean protectSurfaceFromRavines,
                               DecorationRegionSettings regionalDecoration) {

    public WorldgenSettings {

        regionalDecoration = regionalDecoration == null ? DecorationRegionSettings.defaults() : regionalDecoration;
    }

    public WorldgenSettings(boolean tree, boolean marker, CreationSettings creation, BiomeExclusions exclusions,
                            FeaturePolicies features, StructurePolicies structures, ExposurePolicies exposure,
                            boolean ravines) {

        this(tree, marker, creation, exclusions, features, structures, exposure, ravines,
            DecorationRegionSettings.defaults());
    }

    public WorldgenSettings(boolean suppressAzaleaTreeGen, boolean suppressAzaleaMarker,
                            CreationSettings worldCreation, BiomeExclusions biomeExclusions,
                            FeaturePolicies featurePolicies, StructurePolicies structures, ExposurePolicies exposure) {

        this(suppressAzaleaTreeGen, suppressAzaleaMarker, worldCreation, biomeExclusions, featurePolicies,
            structures, exposure, true);
    }

    public WorldgenSettings(boolean suppressAzaleaTreeGen, boolean suppressAzaleaMarker) {

        this(suppressAzaleaTreeGen, suppressAzaleaMarker, CreationSettings.defaults(), BiomeExclusions.defaults(),
            FeaturePolicies.defaults(), StructurePolicies.defaults(), ExposurePolicies.defaults());
    }

    private static final Json5Document DEFAULTS = ConfigValues.defaults("""
        {
            world_creation: {
                biome_region_size: 1.0,
                continental_size: 1.0,
                land_ocean_balance: 0.0,
                river_spacing: 1.0,
                underground_rivers: true,
            },
            regional_decoration: {
                size: 1.0,
                blending: 0.2,
                biomes: {},
            },
            biome_exclusions: {
                excluded: [],
                fallback_biome: 'minecraft:plains',
            },
            structures: {
                suppress_exposed_trail_ruins: false,
                suppress_trail_ruins_marker: false,
                suppress_exposed_ruined_portals: false,
                suppress_exposed_shipwrecks: true,
                suppress_exposed_ocean_ruins: true,
                suppress_exposed_mineshafts: true,
            },
            features: {
                suppress_exposed_water_springs: true,
                suppress_exposed_lava_springs: true,
                suppress_exposed_lava_lakes: true,
                suppress_exposed_sulfur_springs: false,
                suppress_sulfur_springs_marker: true,
                suppress_azalea_tree_gen: false,
                suppress_azalea_marker: false,
                suppress_sand_disks: true,
                suppress_clay_disks: true,
                suppress_gravel_disks: true,
                suppress_non_ore_deposits: true,
                protect_surface_from_carvers: false,
                protect_surface_from_ravines: true,
                suppress_initial_iceberg_snow: true,
                restrict_initial_jagged_peaks_snow: true,
                suppress_vanilla_icebergs: true,
            },
        }
        """);
    private static final String HELP = """
        RTG world generation. Restart the game or dedicated server after changing these options.
        Structure and feature controls initialise each world's rtg/generation.json5 on first load.
        Edit that world file to change its generation after restarting; existing chunks are not rewritten.
        In multiplayer, the server controls generation. Biome exclusions below remain global.

        world_creation sets defaults for NEW RTG worlds only; existing worlds keep their saved values.
        biome_region_size: 0.5 to 2.0, default 1.0. Scales climate regions, not every individual biome. Below 1 makes regions smaller; above 1 makes them larger.
        continental_size: 0.5 to 2.0, default 1.0. Larger values spread landmass patterns farther apart.
        land_ocean_balance: -1.0 to 1.0, default 0.0. Negative favours ocean, positive favours land; not a percentage.
        river_spacing: 0.5 to 2.0, default 1.0. Multiplies river spacing; valleys and landmarks can move.
        underground_rivers: true by default. Allows rivers to pass beneath mountains. New worlds only.
        Single-player players can override these defaults on the RTG Settings creation screen.

        biome_exclusions.excluded: list of biome IDs excluded from new RTG Overworld generation, including caves.
        Unknown IDs are ignored with a warning. The fallback biome is protected from exclusion.
        fallback_biome: one supported non-cave Overworld biome; default minecraft:plains.
        Eligible alternatives are tried first. Cave exclusions fall back to the non-cave biome.
        A fallback in an ocean or river changes the biome, not the terrain or water; surfaces and spawning may differ.

        features.suppress_azalea_tree_gen: suppress naturally generated azalea trees. Default: false.
        features.suppress_azalea_marker: suppress the replacement rooted-dirt marker. Default: false.
        With tree suppression off, normal trees generate and the marker option is ignored.
        With both options on, neither the tree nor its replacement marker is placed. Native rooted dirt also skips blocks with air directly above.
        Player-grown trees are unaffected. Marker means a small surface clue, not a new structure.

        structures.suppress_exposed_trail_ruins: keep buried ruins, omit exposed blocks and native bury mounds. Default: false.
        structures.suppress_trail_ruins_marker: omit the suspicious-gravel clue with native common archaeology loot. Default: false.
        With exposed suppression off, native Trail Ruins return and the marker switch is ignored.
        structures.suppress_exposed_ruined_portals and suppress_exposed_mineshafts: reject the whole candidate if any piece extends above Y60 (Y60 is allowed). This is a height limit, not an enclosure check; portal scatter is not included.
        structures.suppress_exposed_shipwrecks and suppress_exposed_ocean_ruins: check water depth and open sky at each piece's four corners and centre; intervening terrain is not checked. Beached shipwrecks are rejected.
        Portal suppression defaults to false; mineshafts, shipwrecks and ocean ruins to true. False restores native eligibility, not guaranteed placement.
        Trail Ruins and sulfur enclosure checks remain bounded and conservative.

        features.suppress_exposed_water_springs and suppress_exposed_lava_springs: reject origins above Y63. Default: true.
        features.suppress_exposed_lava_lakes: reject origins above Y63 and roofless excavation footprints. Default: true.
        This height approximation also suppresses high caves and can allow exposed low springs.
        BOP's native volcano-pool exception remains separate.
        features.suppress_exposed_sulfur_springs: retain buried native content, omit exposed treatment. Default: false.
        features.suppress_sulfur_springs_marker: omit the optional lone sulfur spike. Default: true.
        With sulfur suppression off, native generation returns and the marker switch is ignored.
        Markers require a real clipped candidate with retained buried blocks and suitable natural ground.
        No suitable marker site means no marker; RTG does not build supporting platforms.

        Other feature switches default to true, except cave-entrance protection.
        suppress_sand_disks, suppress_clay_disks, suppress_gravel_disks: false restores native patches.
        suppress_non_ore_deposits: false restores native dirt, gravel, granite, diorite and andesite placement.
        Resource ores are unaffected. Detailed deposit authoring stays in data definitions.
        protect_surface_from_carvers: default false. True protects the surface from cave carvers and noise-cave entrances.
        protect_surface_from_ravines: default true. Protects the surface from the canyon carver; underground ravines remain.
        suppress_initial_iceberg_snow and restrict_initial_jagged_peaks_snow affect generation snow only.
        Weather and player-placed snow are unchanged.
        suppress_vanilla_icebergs: false restores native icebergs and blue ice.
        Enabling native icebergs alongside RTG iceberg brushes can generate both.

        Invalid values use defaults without replacing your text. Only real booleans are accepted.
        RTG maintains text inside marked help blocks; keep personal comments outside them.
        """;

    private static Map<String, String> help() {

        var help = new LinkedHashMap<String, String>();
        help.put("worldgen", HELP.strip() + "\n\n" + PerformanceGuide.text());
        help.put("world_creation.biome_region_size",
            "Climate region scale: 0.5 to 2.0, default 1.0. Smaller values give smaller regions. New worlds only.");
        help.put("world_creation.continental_size",
            "Landmass pattern scale: 0.5 to 2.0, default 1.0. Larger values spread patterns farther apart. New worlds only.");
        help.put("world_creation.land_ocean_balance",
            "Land/ocean bias: -1.0 to 1.0, default 0.0. Negative favours ocean; positive favours land. New worlds only.");
        help.put("world_creation.river_spacing",
            "River spacing scale: 0.5 to 2.0, default 1.0. Larger values spread rivers farther apart. New worlds only.");
        help.put("world_creation.underground_rivers",
            "Allow rivers beneath mountains. Default true. New worlds only; saved worlds retain their choice.");
        help.put("biome_exclusions.excluded",
            "Biome IDs excluded from new generation. Unknown IDs are ignored; the fallback biome cannot be excluded.");
        help.put("biome_exclusions.fallback_biome",
            "Supported non-cave biome used when no eligible alternative remains. Cave exclusions use the non-cave biome. Does not remove ocean water.");
        help.put("structures.suppress_exposed_trail_ruins",
            "Keep buried Trail Ruins while omitting exposed blocks and burial mounds. False restores normal ruins.");
        help.put("structures.suppress_trail_ruins_marker",
            "Omit the suspicious-gravel archaeology marker. Only applies when exposed Trail Ruins are suppressed.");
        help.put("structures.suppress_exposed_ruined_portals",
            "Reject the whole portal if any structure piece extends above Y60. Portal scatter is not included.");
        help.put("structures.suppress_exposed_shipwrecks",
            "Reject beached wrecks and pieces that fail sampled open-water depth checks. False restores native eligibility.");
        help.put("structures.suppress_exposed_ocean_ruins",
            "Reject ruins that fail sampled open-water depth checks. False restores native eligibility.");
        help.put("structures.suppress_exposed_mineshafts",
            "Reject the whole mineshaft if any piece extends above Y60, including high underground mineshafts.");
        help.put("features.suppress_exposed_water_springs",
            "Reject water spring origins above Y63, including high caves. Lower exposed springs can still generate.");
        help.put("features.suppress_exposed_lava_springs",
            "Reject lava spring origins above Y63, including high caves. Lower exposed springs can still generate.");
        help.put("features.suppress_exposed_lava_lakes",
            "Reject lava lake origins above Y63 and excavation footprints without a roof. BOP volcano pools have a separate exception.");
        help.put("features.suppress_exposed_sulfur_springs",
            "Keep buried sulfur spring content while omitting exposed treatment. False restores native springs.");
        help.put("features.suppress_sulfur_springs_marker",
            "Omit the lone sulfur spike marker. When false, try suitable ground within two blocks; skip if unsuitable. Requires exposed spring suppression.");
        help.put("features.suppress_azalea_tree_gen",
            "Suppress naturally generated azalea trees. Player-grown trees are unaffected.");
        help.put("features.suppress_azalea_marker",
            "Omit the rooted-dirt marker and native rooted dirt with air directly above. Only applies when azalea trees are suppressed.");
        help.put("features.suppress_sand_disks",
            "Suppress native sand disks. False restores native patch placement; beaches are unaffected.");
        help.put("features.suppress_clay_disks",
            "Suppress native clay disks. False restores native patch placement.");
        help.put("features.suppress_gravel_disks",
            "Suppress native gravel disks. False restores native patch placement; underground deposits use the setting below.");
        help.put("features.suppress_non_ore_deposits",
            "Apply RTG height and biome restrictions to dirt, gravel, granite, diorite and andesite deposits. False restores native placement. Resource ores are unaffected.");
        help.put("features.protect_surface_from_carvers",
            "Protect the surface from cave carvers. False restores normal carving near the surface.");
        help.put("features.protect_surface_from_ravines",
            "Protect the surface from canyon carvers. Underground ravines remain. Default true.");
        help.put("features.suppress_initial_iceberg_snow",
            "Apply RTG iceberg snow suppression during generation. Weather and player-placed snow are unaffected.");
        help.put("features.restrict_initial_jagged_peaks_snow",
            "Restrict initial snow in Jagged Peaks, Frozen Peaks and Grove to snow blocks. "
                + "Weather and player-placed snow are unaffected.");
        help.put("features.suppress_vanilla_icebergs",
            "Suppress native icebergs and blue ice. False can generate native icebergs alongside RTG iceberg brushes.");
        help.put("regional_decoration.size",
            "Decoration region size relative to biome region size: 0.125 to 16, default 1.0.");
        help.put("regional_decoration.blending",
            "Boundary blending proportion: 0 to 0.4, default 0.2. Pure region cores are retained.");
        help.put("regional_decoration.biomes",
            "Optional biome ID objects containing size and/or blending. Omitted values inherit the global setting.");
        return help;
    }

    public static WorldgenSettings defaults() {

        var policies = GenerationPolicies.gameplayFriendly();
        return new WorldgenSettings(false, false, CreationSettings.defaults(), BiomeExclusions.defaults(),
            policies.features(), policies.structures(), policies.exposure(), true);
    }

    public static SettingsLoad<WorldgenSettings> load(Path path) {

        var values = ConfigValues.load(path, DEFAULTS,
            help(), Map.of("features.restrict_stone_deposits", "suppress_non_ore_deposits"));
        var features = values.section("features");
        var settings = new WorldgenSettings(features.bool("suppress_azalea_tree_gen", false),
            features.bool("suppress_azalea_marker", false), CreationSettings.read(values.section("world_creation")),
            BiomeExclusions.read(values.section("biome_exclusions")), FeaturePolicies.read(features),
            StructurePolicies.read(values.section("structures")), ExposurePolicies.read(features),
            features.bool("protect_surface_from_ravines", true),
            DecorationRegionSettings.read(values.section("regional_decoration")));
        return values.result(settings);
    }
}
