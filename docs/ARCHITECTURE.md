# Architecture

This guide is for contributors, fork maintainers and mod authors integrating with RTG. It describes the main responsibilities and where to start when making a change. Registration contracts and examples belong in the [decoration API](DECORATION_API.md) and [definition layering](DEFINITION_LAYERING.md) guides.

## Modules and loader boundaries

RTG uses Minecraft's noise-based chunk generator with its own terrain functions, biome source, surface treatments and decoration recipes. The generation implementation is shared between Fabric and NeoForge.

| Location | Responsibility |
| --- | --- |
| `common/src/main` | Shared runtime code and resources, including generation, configuration, integration contracts and server-side behaviour. |
| `common/src/client` | Shared client code, including settings screens, colour rendering and screenshot diagnostics. |
| `fabric` | Fabric entrypoints, event registration, networking, contributor discovery and loader metadata. |
| `neoforge` | NeoForge equivalents, plus adaptations required by its patched Minecraft behaviour. |
| `workbench/common`, `workbench/fabric`, `workbench/neoforge` | The separate development mod and its loader adapters. Workbench isn't included in the RTG runtime JAR. |

PinkLib is a separate dependency providing shared infrastructure and UI components. RTG's `platform` package defines its own loader-facing services. Shared code calls these services, and the loader artifacts provide their implementations through Java service discovery.

Terrain, surface and decoration changes normally belong in `common`. Loader-specific APIs belong in the corresponding loader module. A shared change still needs validation on both loaders, particularly when it touches Minecraft internals or mixins. Common code must also preserve the boundary between client classes and dedicated-server code.

## World setup and generation

[Rtg](../common/src/main/java/com/whichonespink/rtg/Rtg.java) performs shared startup registration. Each loader calls it at the appropriate point in its registration lifecycle. World setup then resolves definitions and settings and binds the biome registry used by that world.

The main generation responsibilities are split across these packages, all under `com.whichonespink.rtg`:

| Package | Responsibility |
| --- | --- |
| `terrain` | Builds and compiles terrain density expressions, supplies geographic signals and samples terrain. |
| `biome` | Selects biomes, resolves registered biome holders and applies biome climate behaviour. Placement rules live under `biome.placement`. |
| `region` | Shares variant identities, weights and regional sampling between decoration and surface generation. |
| `surface` | Chooses and applies surface materials, including rock, snow, shading, coasts and water beds. |
| `decoration` | Coordinates biome recipes and executes brushes and feature generators. |
| `generation` | Connects RTG to Minecraft's generation lifecycle, applied world settings, protection rules and shared generation optimisations. |
| `definition` | Resolves contributed definitions and edits into the settings used by a world. |
| `config` | Reads, validates and saves user configuration. |
| `compat` | Integrates specific mods, including Biomes O' Plenty and TerraBlender. |

Terrain shape and biome placement are related but separate. Terrain expressions describe the land, while placement uses climate and geographic information to choose biomes. Changing a biome's placement doesn't by itself change the terrain formula. Surfaces and decorations then determine much of that biome's visible treatment.

`TerrainBuilder` assembles the terrain expressions. `TerrainResources` creates the resource templates, and `TerrainCompilation` resolves and decodes them into Minecraft generation settings. `RtgBiomeSource` handles biome selection and registry binding.

Decoration isn't one final pass after all native features. `DecorationEngine` coordinates recipe phases around Minecraft's feature stages, prepares coastal and water surfaces before vegetation, and delegates brush execution to `BrushExecutor`. Recipe order and the choice to run before or after native vegetation affect the result.

## Definitions, configuration and integration

Bundled resources provide RTG's starting world generation. Definition contributors and data packs can supply supported edits, which are resolved for the world rather than applied as arbitrary mutations during chunk generation. User configuration is a separate input for controls such as generation exclusions and colour preferences. Saved world settings also matter, so a current config file isn't a complete description of an existing world's generation.

For addons, start with the integration contracts and [examples](../examples/README.md). Decoration implementations use `api.decoration`, and definition contributions use `api.definition`. Biome placement also has contributor interfaces under `biome.placement`. Fabric discovers contributors through entrypoints, while NeoForge reads contributor declarations from mod properties. The shared implementation consumes those contributions through the same discovery interface.

Use the relevant contribution mechanism instead of depending on runtime implementation classes merely because they're public. Java visibility alone doesn't establish an addon contract. Adding biome support can involve placement, surfaces, decorations and colours, so check each responsibility rather than assuming registration alone provides a complete treatment.

## Client and server responsibilities

The server owns world generation. RTG can generate a server world without RTG being installed on joining clients, although other mods that add content may require their own client installation.

Biome colours live under `biome.colour`. The server includes resolved colours in outgoing biome registry data, allowing clients without RTG to display them. RTG clients also receive the information needed for local colour preferences, native-colour restoration and RTG-specific grass variation. Rendering hooks and settings screens stay in client source sets.

Workbench is a separate authoring tool that uses RTG's shared generation systems. Its editors, nursery, previews and world-regeneration workflow belong to Workbench. Normal RTG world creation and generation must work without it.

## Where to start

| Task | Starting point |
| --- | --- |
| Change mountain or river shape | `terrain`, its density functions and the relevant terrain settings. |
| Change where a biome appears | `biome.placement` and its placement definitions. |
| Change a biome's surface materials | `surface` and its resolved surface settings. |
| Change vegetation or other decorations | Recipes and brushes under `decoration`, then the relevant generator under `decoration.feature`. |
| Add support for another mod's biomes | Contribution contracts and `compat`, checking placement and appearance separately. |
| Change colour inheritance or synchronisation | `biome.colour`, its client code and the loader networking adapters. |
| Investigate generation performance | Profile the affected stage first, then inspect its implementation and cache ownership. Shared generation and terrain sampling have different cache lifetimes. |

When changing generation code, account for random consumption, evaluation order, registry binding and cache lifetime as well as the immediate result. Resource identifiers and serialized settings are part of saved-world behaviour. A package or class rename doesn't automatically justify changing them.

Builds and automated checks establish specific contracts. In-game review is still needed for terrain appearance, biome distribution and performance under sustained exploration.
