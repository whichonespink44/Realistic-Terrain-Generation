# Configuration

This guide describes configuration ownership, persistence and application for contributors and mod authors. Supported definition edits and decoration contributions are documented in [definition layering](DEFINITION_LAYERING.md) and the [decoration API](DECORATION_API.md).

## Files and ownership

RTG resolves the loader's configuration directory and stores its JSON5 files under `config/rtg`. These files are instance settings, not a complete snapshot of an individual world's generation.

| File | Responsibility | Application |
| --- | --- | --- |
| `worldgen.json5` | World-creation defaults, biome exclusions and generation policies. | Loaded at startup. Creation defaults seed new worlds, while generation policies govern subsequent generation. |
| `performance.json5` | Terrain preparation for all local RTG worlds. | Read when opening a single-player world or starting a dedicated server. |
| `client.json5` | Client rendering and diagnostic preferences. | Loaded by client code. General changes require a client restart. |
| `biome-colours.json5` | Colour preferences, interpreted according to client or dedicated-server ownership. | Local preferences can reload in game. Dedicated-server changes require a restart and reach clients on connection. |

In multiplayer, the server owns generation settings. Current World uses an optional request/save protocol: all connected RTG clients can read its saved snapshot, while the server checks operator permission before saving. New World Defaults edits the client's local configuration, even when connected to a server. Client colour preferences affect only that client.

The settings types and their loaders live in `config`. `WorldgenConfig` holds the process-wide worldgen settings. Client configuration is handled in client source sets so dedicated-server loading doesn't depend on rendering classes.

## Loading, validation and persistence

`Json5Document` preserves document text while applying targeted changes. `Json5ConfigFile` adds missing defaults, maintains RTG-owned help blocks and applies declared aliases. Typed readers then validate the values consumed by the runtime.

Invalid values produce warnings and use fallback values in memory. A malformed or unreadable file isn't replaced merely because it failed to load. Unknown entries and user comments should survive routine updates. Avoid replacing a parsed document with a newly serialized object, which can discard that information.

Sparse override files distinguish their initial contents from later defaults. A new colour file can be seeded with useful entries without treating a deliberately removed override as a missing required setting. Preserve this distinction when adding defaults or changing migration behaviour.

`ConfigFileSnapshot` validates the expected revision before replacement, writes through a temporary file and requires an atomic move. Unchanged content isn't rewritten. Recovery copies live in `config/rtg/tmp/`, with the five newest matching copies retained per file after successful saves. Cleanup failures are reported without turning a completed save into a failed one.

Atomic replacement protects an individual file. It doesn't make changes across multiple files atomic, and revision checks aren't a filesystem lock against another editor.

## Editing and application

`ConfigEditingSession` owns drafts, input validation and saving. Opening a screen or changing a control doesn't immediately save the draft. Before writing, the session reads the current files and merges edits, reporting conflicting changes rather than silently overwriting them.

The session prepares all changed documents before replacing any files. If a later write fails, it attempts to restore earlier writes using checks against the exact revisions it installed. Recovery can also fail, so callers must report partial results and retain unsaved drafts instead of assuming the operation was all-or-nothing.

Saving a document and installing its values into the running game are separate operations. Current-world generation and general client settings require a restart. Saving new-world defaults refreshes the local defaults for future creation without changing an active generation snapshot. Colour saves can refresh the local palette and rendered chunks, while colour previews remain temporary and must restore the previous state when cancelled.

Use the editing and file abstractions when changing configuration UI. Writing directly from an individual control would bypass conflict detection, validation and the shared save workflow.

## Generation policies

`GenerationPolicies` stores concrete generation restrictions; `GenerationPreset` derives Gameplay-friendly, Director's Cut or Custom from those values. Switching presets preserves regional size, blending and per-biome overrides. Editing those settings alone keeps the selected preset. Presets also exclude world layout, colours, biome exclusions and addon settings. Global `worldgen.json5` values initialise a missing world file; explicit creation-screen choices take precedence for new worlds.

`WorldGenerationFile` owns `<world>/rtg/generation.json5`. Startup binds an immutable snapshot to `RtgBiomeSource` before compiling terrain. Saving changes the next-startup file, never the active snapshot or its cached density graph. Recovery copies are retained under the world's `rtg/tmp` directory. Malformed files are reported without being overwritten.

The optional network protocol bounds strings, resolves paths only on the server, checks operator/owner permission on every save, and compares a file-content revision before using the guarded file writer. Clients retain drafts after errors or conflicts. Re-create reads the saved world policy, including offline edits; it does not capture unsaved editor drafts.

Cave-entrance protection controls ordinary cave carvers and the upper noise-cave expression. The surface-ravine switch separately gates canyon carvers while retaining underground ravines. Neither promises to eliminate every cave opening that resembles a ravine.

## World settings and definition boundaries

World-creation controls are initial inputs to a new world. Their selected values are persisted with world metadata and the biome source, so changing shared defaults doesn't silently change an existing world's layout. Applied generation settings are resolved through `generation.settings`, including `WorldSettingsSnapshot`.

World definitions and user configuration have different responsibilities. Definition contributions supply authored content and supported edits. Configuration supplies policies and preferences such as biome exclusions or native-feature suppression. Workbench drafts are another authoring input, not a substitute for normal configuration files.

For integrations, preserve these boundaries:

- Biome exclusions change selection, not the underlying terrain shape. A fallback biome doesn't turn ocean terrain into plains terrain.
- A feature-restoration option can allow a registered native feature to run. It doesn't register a missing feature or override another mod's cancellation.
- Recipe contributions and native-feature attachments remain subject to applicable generation policies.
- Marker definitions describe materials and bounded placement settings. Normal configuration controls whether the corresponding suppression and marker behaviour is enabled.

Consult the relevant runtime policy when changing these interactions. A saved boolean alone doesn't describe every condition under which a feature can generate.

## Colour resolution and synchronisation

Colour resolution separates the authored world palette from dedicated-server preferences and local client preferences. Explicit local preferences take priority over explicit server preferences, which take priority over the world palette. Within each preference layer, biome properties take priority over namespace properties, then global properties.

This ordering is per property. A local global water override can therefore beat a server's biome-specific water override without replacing unrelated colours. Grass-variation properties also inherit individually.

The seven colour fields are `water`, `grass`, `foliage`, `dry_foliage`, `sky`, `fog` and `water_fog`. The resolver supports these policies in addition to explicit colours:

| Policy | Meaning |
| --- | --- |
| `INHERIT` | Continue through the remaining scopes and layers as if the property were absent. |
| `NATIVE` | Restore original biome colour behaviour, including native modifiers where applicable. |
| `GLOBAL` | Use the strongest available global preference, bypassing lower biome and namespace preferences. |
| `STANDARD_WATER` | For water only, use the global preference when native water is Minecraft's standard colour, otherwise retain native water. |

Global preferences accept explicit colours, `NATIVE` and `INHERIT`. The other policies apply at namespace or biome scope. Keep validation and resolution consistent when adding or changing a policy.

On a dedicated server, `GrassColourRuntime` prepares the resolved palette. `ServerBiomeColours` overlays colour fields in outgoing biome registry data without mutating the live biome registry. Clients without RTG can display these colours using Minecraft's normal synchronisation.

RTG clients additionally receive the palette information needed for local overrides, native restoration and grass variation. Original native values must remain available separately from resolved server colours. Disconnect cleanup and preview restoration must not leave one world's palette active in another. RTG-specific grass variation requires RTG on the client.

Singleplayer applies the local preference file above the world palette without also treating it as a separate dedicated-server preference layer. Local previews must not become another player's server palette.

## Adding or changing a setting

Start with the typed settings class and the code that consumes the value. Decide whether the setting belongs to instance configuration, saved world state, a contributed definition or client preferences before adding a key.

For a normal configuration option:

1. Define its default, accepted type, bounds and fallback behaviour in the relevant settings loader.
2. Add maintained help text and any deliberate compatibility aliases. Treat persisted keys as a compatibility concern, even when Java names change.
3. Update `ConfigSettings` where the option uses the shared scalar controls, including its category, bounds and any inverted display meaning. Colours and biome exclusions use dedicated editors.
4. Add the appropriate translations and explain when the change takes effect.
5. Connect the runtime consumer without bypassing server ownership or saved-world settings.
6. Check invalid input, missing values, preservation of unrelated content and the relevant save or reload path. Validate both loaders when lifecycle, platform or networking behaviour is involved.

Keep defaults and validation aligned across the loader, editor metadata and runtime consumers. Generated config help is the detailed setting reference, so avoid maintaining a second exhaustive catalogue of values in this guide.

## Terrain preparation

Leave `config/rtg/performance.json5` at its default for normal play. If another mod changes
biome generation and you cannot see its changes, try `optimised` first. If the issue persists,
try `standard`. Change only the value of `terrain_preparation`.

| Value | Effect |
| --- | --- |
| `aggressive` | Default. Delays chunk preparation where terrain blending is absent. This can bypass hooks into vanilla biome generation. Releases cached terrain calculations after carving. |
| `optimised` | Keeps the usual biome generation path and releases cached terrain calculations after carving. |
| `standard` | Keeps the usual biome generation path and cache lifetime. |

Close and reopen the world after editing. On a dedicated server, edit the server's file
and restart the server. Check the startup log for `RTG terrain preparation`. Compare fresh
chunks at the same coordinates in separate test worlds with the same seed and settings.
Switching modes leaves existing chunks alone.

## Regional biomes

Open **Regional biomes** in the generation settings for new-world defaults or Current World.
Surface treatments and decoration recipes use the same regional distribution. Increasing region
size gives each variant more room. Increasing blending gives neighbouring variants more room to
mix near a boundary. Neither changes the recipe or its assignment weight. The size of individual
ground patches is a separate [pack setting](DEFINITION_LAYERING.md#regional-surfaces).
Current-world editing retains the normal owner/operator permissions and review/save flow.

- **Region size:** multiplier from 0.125 to 16, default 1. Larger values produce broader territories.
  Nominal spacing is 1024 blocks multiplied by the world's biome region size and this setting.
  Regions are independent per biome; their boundaries need not follow physical biome boundaries.
- **Blending:** proportion from 0 to 0.4, default 0.2. Larger values broaden mixtures near boundaries;
  the cap retains unmixed cores. Zero produces abrupt variant ownership changes.
- **Biome overrides:** size and blending inherit independently from the global values. Removing an
  override restores inheritance. A biome without multiple eligible variants has nothing to blend.

For file configuration, use `regional_biomes` in `config/rtg/worldgen.json5` for future-world
defaults, or `<world>/rtg/generation.json5` for an existing world's saved policies:

```json
{
  "regional_biomes": {
    "size": 1.0,
    "blending": 0.2,
    "biomes": {
      "minecraft:forest": { "size": 0.5, "blending": 0.3 },
      "minecraft:birch_forest": { "blending": 0.1 }
    }
  }
}
```

Merge this section into the appropriate existing document; do not replace its other settings.
Saved current-world changes take effect after reopening/restarting, and only newly generated chunks
receive the new surfaces and decorations. Existing ground and vegetation stay in place.
Changing region geometry, weights or IDs can move future assignments. Use a disposable world
to compare changes.
