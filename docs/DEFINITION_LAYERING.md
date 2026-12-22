# Definition layering

RTG definitions let data packs and addons change generation settings without copying an entire biome
recipe or replacing RTG's implementation. This guide covers the document format, loading order and Java
contributor API. See [configuration](CONFIGURATION.md) for the separate user and server configuration system.

## Definitions and layers

Four concepts make up the system:

| Concept | Meaning |
| --- | --- |
| Definition | A named JSON object containing settings for a supported generation domain. |
| Edit | An operation that changes part or all of a definition. |
| Transaction | An ordered group of edits accepted or rejected together. |
| Layer | A source of transactions, such as a mod contributor or data pack resource. |

Every definition has a namespaced `type` and `definition` ID. For example, `rtg:surface` identifies the
surface domain, while `rtg:settings` selects its settings document. A transaction has its own ID for
tracking and diagnostics. These IDs don't register Minecraft biomes, blocks or features.

RTG resolves definitions at world startup, before level construction and spawn generation:

1. Load the baseline definitions and applicable world settings.
2. Apply mod contributions in ascending provider-ID order.
3. Apply data packs from lower to higher pack priority.

Within a pack, resource identifiers sort lexically. Within a resource, transactions and their edits run
in the supplied order. Later edits see the accepted results of earlier transactions.

Explicit configuration policy still takes precedence where applicable. For example, a definition can't
bypass biome exclusions or a disabled generation feature. Those policies can be enforced when settings
are bound or generation runs. They aren't all represented by a final definition transaction. Colour
preferences have their own client and server precedence, described in [configuration](CONFIGURATION.md).

## Supported definition types

| Type | Definition IDs | Contents |
| --- | --- | --- |
| `rtg:placement` | Named placement documents, such as `rtg:woodland_hosts` | Biome selection rules, conditions and candidates. Referenced biomes must already be registered. |
| `rtg:terrain` | `rtg:settings` | Elevation, factor, jaggedness, hills, coast, terrain/profile controls and simplex settings. World creation values aren't part of this document. |
| `rtg:surface` | `rtg:settings` | Terrestrial treatments under `ground`, water treatments, coastal cliffs, ocean floors, underground rivers and snowfall. |
| `rtg:regions` | `rtg:settings` | Ordered regional biome variants with stable IDs, names and assignment weights. |
| `rtg:decoration` | `rtg:settings` | Biome recipes containing native feature controls and ordered brushes or regional variants. |
| `rtg:colours` | `rtg:settings` | Authored biome colour defaults and grass variation. |
| `rtg:markers` | `rtg:settings` | Material and footprint settings for azalea, Trail Ruins and sulfur spring markers. |
| `rtg:native_features` | `rtg:settings` | Native feature attachments to existing biomes. |

The seven `rtg:settings` documents are required. Removing one fails validation. Individual fields and
entries can be edited where their domain permits it. Adding a new type name doesn't create a new domain.

Terrain, surface, region, decoration, colour, marker and attachment definitions currently target the RTG
Overworld. Other RTG biome sources can receive placement definitions without those authoring domains.

## Default definition reference

The [generated definition reference](reference/definitions/DEFINITION_REFERENCE.md) lists every shipped definition with
its type, ID and complete JSON body. It includes RTG's baseline placement and a separate view with RTG's
BOP placement contribution applied. These are reference documents, not installable transaction packs.

The reference uses approved bundled settings, including optional-mod entries already authored there.
It doesn't include your saved worlds, local configuration, third-party contributors or data pack edits.
World-creation values aren't part of the editable terrain document.

Run `./gradlew generateDefinitionReference` to export into `build/reference/definitions`, or
`./gradlew updateDefinitionReference` to refresh the tracked reference. Review the generated diff before
committing. `./gradlew verifyDefinitionReference` and the normal root `check`/`build` reject a stale
reference. Gradle project refresh doesn't run the exporter, and normal builds don't rewrite documentation.

## Creating a data pack

Place definition files at `data/<namespace>/rtg/definitions/<name>.json` inside a data pack with a valid
`pack.mcmeta`. Definition files use JSON, not the JSON5 format used by RTG's normal configuration files.

This example sets the Badlands cover threshold to 45 degrees and keeps the existing edge variation.

```json
{
  "version": 1,
  "transactions": [
    {
      "id": "example:badlands_sand",
      "edits": [
        {
          "action": "patch",
          "type": "rtg:surface",
          "definition": "rtg:settings",
          "path": "/ground/features/minecraft:badlands/cover",
          "value": { "threshold": 45.0 }
        }
      ]
    }
  ]
}
```

Here, `path` selects an existing object and `value` supplies the members to merge into it. Other biome
entries in that object remain unchanged. The [surface example pack](../examples/packs/surface) provides
a complete pack layout.

RTG reads **every visible copy of a definition resource in pack order**. A higher-priority file at the
same resource path doesn't automatically replace the lower-priority file. Its transactions apply after
those from the lower-priority pack. Minecraft resource filters still determine which resources are visible.

## Edit operations and stable paths

| Action | Target requirement | Effect |
| --- | --- | --- |
| `add` | Must not exist | Adds a definition, object member or stable-ID array entry. |
| `replace` | Must exist | Replaces the selected value, including a scalar or whole list. |
| `patch` | Must be an existing object | Recursively merges object members, preserving unrelated members. |
| `remove` | Must exist | Removes the selected target. Don't supply `value`. |

A patch can add or update scalar members inside an object. It can't contain null or arrays, or replace
an existing array. Use `replace` for a scalar selected directly by the path or for a whole list.
JSON null isn't a deletion instruction. An explicit null replacement is only useful if the target domain
accepts it.

An empty `path` selects the whole definition. Definition values must remain objects, and domain
validation still decides whether a root can be added, replaced or removed. Parent objects must exist
when navigating a nonempty path.

### Object members and array entries

Object members use their literal names. Array entries use `@` followed by the entry's stable string ID.
Numeric array positions aren't supported.

For example, `/biomes/minecraft:forest/brushes/@rtg_example:rock_pile/settings/height`
selects the rock pile height in Forest's base recipe. To change it, use `replace` with a numeric value.
A patch to the brush's `settings` object could instead supply `{ "height": 3 }`.
A base brush at `/biomes/<biome>/brushes/@<brush>` affects every inheriting variant.
To edit a saved override, use `/biomes/<biome>/variants/@<variant>/brushes/@<brush>`.
Only overrides with `inherit` set to false control generation.

Path segments use JSON Pointer escaping:

| Character in a member name or ID | Escape |
| --- | --- |
| `~` | `~0` |
| `/` | `~1` |

The group ID `rtg:woodland/steep_hosts` therefore becomes `@rtg:woodland~1steep_hosts` in an array path.
For example, `/groups/@rtg:woodland~1steep_hosts` selects that group.

An added or replaced array entry must have an `id` matching its selector. Edits can't rename selected
entries. To rename one, remove it and add a new entry, updating any references in the same transaction.

Array additions append by default. An optional `before` field can name an existing entry's ID to insert
before it. Supply the ID itself, without an `@` prefix or path escaping. `before` is only valid for array
additions. Lists whose entries don't have stable IDs must be replaced as a whole.

## Contributing definitions from Java

Implement `DefinitionContributor` from `com.whichonespink.rtg.api.definition` and submit transactions
through the supplied `DefinitionSink`. The [ForestPlacement example](../examples/api/src/main/java/example/rtg/ForestPlacement.java)
shows an addition to an existing placement document.

Declare one contributor per mod using the `rtg-definitions` key. These snippets belong inside your mod's
normal metadata and aren't complete mod descriptors.

For Fabric, add an entry in `fabric.mod.json`:

```json
{
  "entrypoints": {
    "rtg-definitions": ["example.rtg.ForestPlacement"]
  }
}
```

For NeoForge, add a property in `META-INF/neoforge.mods.toml`:

```toml
[modproperties.rtg_example]
rtg-definitions = ["example.rtg.ForestPlacement"]
```

Replace `rtg_example` with your mod ID and use your contributor's actual fully qualified class name.
NeoForge constructs the class through a public no-argument constructor. The implementation can be shared
between loaders. RTG identifies each provider as `<mod-id>:definitions`.

Contributors run during definition resolution, before data packs. Don't assume the callback runs only
once for the lifetime of the process. The sink is valid only during the callback and on its calling
thread. Don't retain it, sample worlds, consume generation randomness or try to mutate live generation.
Only submit optional-mod references when their dependencies are available.

Custom decoration implementations use the separate `rtg-decorations` registration described in the
[decoration API guide](DECORATION_API.md). A definition contributor supplies settings and recipe edits,
not the Java implementation of a new decoration type.

## Validation and diagnostics

RTG applies each transaction to a detached copy of the current definitions, then validates the complete
result. Validation includes supported document types, required settings, value ranges and relevant
registry references. Related edits can be submitted together so references are valid when the transaction
is checked. A rejected transaction doesn't leave partially applied edits behind.

| Failure | Result |
| --- | --- |
| Malformed JSON, unsupported document version or invalid top-level fields | That resource is skipped. |
| Malformed transaction or an edit rejected during application or domain validation | That transaction is skipped. Valid neighbouring transactions and previously accepted layers remain. |
| Contributor throws during its callback | All submissions queued by that callback are discarded. |
| Invalid required baseline | Startup can fail before contributions are applied. |

RTG logs definition warnings with source information and, where available, the transaction and failing
edit. Check those warnings if a pack loads but its intended changes don't appear. Duplicate contributor
registrations and failures to construct contributor classes are initialization errors, not ordinary
rejected definition transactions.

Use unique transaction IDs within a source. Reusing an ID under the same origin is rejected, including
when its earlier application failed. The same ID in another resource or pack layer has a different origin.

A document can contain at most 1,024 transactions, each with 1 to 1,024 edits. A Java contributor can queue
at most 1,024 transactions per callback. Paths allow at most 64 segments, and recursive object patches
also have a depth limit. Domain-specific limits apply in addition to these structural limits.

## Lifecycle and compatibility

Each world startup resolves its own settings from the applicable baseline, mod contributions and selected
packs. Existing world settings and loaded native recipe/surface resources can contribute to that baseline.
World creation choices are stored separately and aren't changed through the terrain definition document.

Generation definitions stay fixed for the session. `/reload` doesn't replace them. Stop and reopen the
world or restart the server after changing definition packs. Existing chunks aren't regenerated, so
changes can create transitions where newly generated chunks meet older terrain. Client colour preferences
remain separately reloadable.

High-level terrain and native surface edits can cause RTG to compile a new generation graph from the
resolved settings. Startup requirements, including world creation settings and mountain-cave support,
can also require compilation. Don't assume that leaving a terrain definition unchanged always preserves
the loaded graph unchanged.

Avoid combining hand-written low-level density or noise overrides with high-level authoring edits to the
same generator. Compilation doesn't reverse-engineer those low-level overrides. Decoration, colour and
runtime ground-rule edits aren't themselves inputs to terrain graph compilation.

The public API provides settings contributions, not a custom terrain algorithm hook. Internal resolver
and compiler classes aren't supported addon API. Compile against the RTG and Minecraft versions you're
targeting. Compatibility isn't guaranteed between Alpha and Beta builds.

## Marker reference and related examples

The `rtg:markers` document requires three entries: `azalea`, `trailRuins` and `sulfurSprings`.
Each entry has the following fields:

| Field | Meaning and range |
| --- | --- |
| `block` | Registered block ID. Placement uses its default state. Air, fluids and unsupported block entities are rejected. |
| `minimumBlocks`, `maximumBlocks` | Target count from 1 to 9, with minimum no greater than maximum. Unsuitable ground can produce fewer blocks or no marker. |
| `radius` | Maximum horizontal radius around the marker anchor, from 0 to 4 blocks. |
| `heightTolerance` | Allowed search step for azalea neighbours, or height difference from the structure marker anchor, from 0 to 2 blocks. |

Defaults are rooted dirt for azalea, with 3 to 5 blocks, radius 2 and height tolerance 1, plus one suspicious
gravel block for Trail Ruins and one sulfur spike for sulfur springs, both with radius and height tolerance 0.

Markers are surface clues, not terrain-shaping features. Configuration still controls whether they're
allowed. Structure markers require retained buried content and suppressed exposed content, and stay
within the available placement bounds. Trail Ruins markers replace suitable surface ground, while sulfur
markers sit above it. Azalea uses a connected search and its underground roots don't depend on marker success.

Brushable Trail Ruins materials receive the native common Trail Ruins archaeology loot table. Other
materials don't gain archaeology loot, and brushable blocks aren't supported for azalea or sulfur markers.
Runtime survival, liquid, support and boundary checks still apply after material validation.

See the [marker example pack](../examples/packs/markers) for a partial override. Missing fields or entries,
unknown materials, fractional sizes and out-of-range values reject the transaction.

Native attachments use `rtg:native_features` / `rtg:settings` and an initially empty `attachments` list.
See [native feature attachments](DECORATION_API.md#native-feature-attachments) for their schema, admission
rules and duplicate-content checks.

The [examples index](../examples/README.md) links complete packs and Java examples, including the rock pile
packs that demonstrate adding, replacing and removing the same brush across multiple pack layers.

## Creation-only addons

[Deeper Oceans](../examples/deeper-oceans/README.md) is a complete two-loader addon and matching data pack.
It demonstrates world-scoped definition contributions, optional creation controls, saved opt-in choices,
and data-pack precedence. The addon and pack are built separately from RTG.


## Regional surfaces

Use the [regional list](reference/definitions/regions/settings.json) to find the ID for a named
variant. A surface override belongs to that ID within one biome. It has no effect on the biome's
location, its assignment weights or its [decoration recipe](DECORATION_API.md#regional-recipe-format).

### Change one material

The [regional surface pack](../examples/packs/regional-surface) changes Young Woodland's rooted
dirt patches to coarse dirt. It keeps the patch outline and leaves Elderwood alone. Enable the
pack before creating an RTG world and look for newly generated Forest in both regions.

The edit targets `rtg:surface` / `rtg:settings`. Follow the path through the
[surface reference](reference/definitions/surface/settings.json).

1. Find `/ground/variants/minecraft:forest/rtg:young_woodland`. Both IDs are object keys.
2. Open `settings/mixes/value`. The variant owns this entire ordered list.
3. Select `@rtg:young_woodland~1rooted_dirt/block`. The escaped slash belongs to the rule ID.
   Replacing the block leaves the ID unchanged so later packs can still target the rule.

This example needs the existing rule. If another pack removed it, the transaction fails.
To customise an inheriting variant, add an override to the biome's map first. For instance,
the following value at `/ground/variants/minecraft:forest/rtg:elderwood` explicitly turns off
surface mixes in Elderwood while preserving its other inherited settings.

```json
{
  "settings": {
    "mixes": { "active": true, "value": [] }
  }
}
```

### Inheritance and blending

Missing settings follow the biome base. Keys such as `base.depth` are literal names with dots.
Set a choice's `active` to false to keep its saved value while following the base. Set
`inherit` to true on the variant override to pause all choices together. Lists replace the
whole inherited list, so later base edits only reach variants that still inherit that list.
Stepped snow and general water policies stay with the biome. Following the biome base
is separate from the [terrestrial mode](#terrestrial-surface-modes). A variant can inherit
a base that uses Extend or Replace.

RTG resolves choices when it loads definitions. It groups identical treatments and skips
regional selection when there is only one effective treatment. Where treatments differ, one
ground column uses a consistent treatment through its top and filler. In a transition zone,
nearby columns tend to make the same choice.

For larger patches within those zones, increase `/ground/patchScale/blocks`. The default is
32 blocks. The accepted range is 1 to 1024. For example, add the following object at
`/ground/patchScale` when absent to make Forest patches smaller while keeping the global default.

```json
{ "blocks": 32, "biomes": { "minecraft:forest": 16 } }
```

Patch scale is independent of [region size and blending](CONFIGURATION.md#regional-biomes).
Beach and Stony Shore use a separate coastal transition based on proximity to the other shore.

### Updating older alpha packs

Move variant identities, names and weights into `rtg:regions` / `rtg:settings`. Keep the base
brush list in `rtg:decoration` and store only independent recipes or saved overrides under
its biome's `variants` list. Check each biome's current IDs before replacing references to
`rtg:default`. Forest uses `rtg:elderwood` for its original variant. A display name change
preserves the ID. An ID change can move regions and decorations. RTG does not convert old packs.

## Terrestrial rock and snow

Each biome can define `ground/features/<biome-id>/treatment`. Rock mixes, regional
materials and snow settings belong to that treatment. See [rock surface controls](ROCK_SURFACE_CONTROLS.md)
for a working patch and the [surface reference](reference/definitions/surface/settings.json)
for complete examples.

Snow cover is independent of rock shading in Replace mode. Set `snow/line/enabled`
to enable it. Fixed snow uses `snow/height`, optionally relative to sea level.
With `snow/climate` enabled, the snowline varies smoothly between `coldSnowline`
and `warmSnowline` using the geographical temperature sampled at Y128.
The temperature bounds use the raw generator signal. The line also controls
edge variation in blocks, maximum slope in degrees and the snow block depth.
Stepped snow, initial snowfall and weather remain separate.

## Coastal cliff surfaces

Coastal painting lives in `rtg:surface` / `rtg:settings`, under `/coastalCliffs`:

- `/coastalCliffs/surfaces`: `STYLED` for regional cliff palettes or `BIOME` for the biome surface treatment.
- `/coastalCliffs/palettes`: the `pale`, `dark`, `warm` and `frozen` palettes.

Each palette contains a `layers` array of `{ "block": "minecraft:calcite", "thickness": 6 }`
objects. A palette accepts 1–8 layers, each 1–32 blocks thick. Layers repeat vertically;
changing thickness does not change cliff height. Replace a whole `layers` array to edit
its ordered contents; these entries do not have stable IDs for array-member paths.
Block choices use default block states. Badlands retain their own surface treatment.

For example, a surface-definition edit can replace `/coastalCliffs/palettes/pale/layers`:

```json
{
  "action": "replace",
  "type": "rtg:surface",
  "definition": "rtg:settings",
  "path": "/coastalCliffs/palettes/pale/layers",
  "value": [
    { "block": "minecraft:calcite", "thickness": 6 },
    { "block": "minecraft:andesite", "thickness": 2 },
    { "block": "minecraft:white_concrete_powder", "thickness": 10 }
  ]
}
```

Cliff heights and coastal geometry remain in `rtg:terrain`. Older terrain edits to
`/coast/palettes` and `/coast/cliffs/surfaces`, including enclosing-object patches
and replacements, remain accepted. They are applied against the compatible legacy
view and moved back to the surface document before the next edit. Old and new paths
therefore follow the same transaction order; later edits win. Resolved documents
and generated reference files contain only the new surface paths.

Workbench exposes the mode and palette editors in **Surface defaults**. Cliff
heights remain in **Terrain**. Saved Workbench snapshots retain their existing
layout and values; loading them requires no manual migration. This relocation adds
no noise sampling or per-block work and does not alter the painting algorithm.

## Underground river wall and ceiling palette

The `rtg:surface` / `rtg:settings` document exposes `/undergroundRivers/palette`:

```json
"undergroundRivers": {
  "palette": {
    "base": "minecraft:stone",
    "firstPatch": "minecraft:andesite",
    "secondPatch": "minecraft:tuff"
  }
}
```

The three named roles share the existing wall and ceiling treatment. They are not
layers or coverage percentages: the existing coherent patch pattern selects each
role. Patch the palette or replace a role such as `/undergroundRivers/palette/base`.
See the [example pack](../examples/packs/underground-river-surfaces).

The starting palette comes from the world's applied authoring settings. Ordered
mod, pack and local definition edits override individual roles. Omitting or removing
a role restores its starting authored value, not the previous pack's value. Older
surface documents without this object retain that authored palette. Unknown roles,
non-string values and unknown replacement block IDs reject the whole transaction.
Installed mod blocks can be selected using their registered IDs.

The painter uses default block states and retains its safety checks: falling blocks,
block entities, fluids, and materials unable to survive or support the required face
are skipped. Only eligible dry rock faces are painted; ores, cave deposits and the
riverbed retain their existing treatment. A registered block is not necessarily
suitable for every wall or ceiling.

This object cannot enable rivers, alter their shape or change lighting. The per-world
switch and Workbench lighting remain separate. Riverbeds use existing riverbed settings.
Workbench palette controls remain under **Terrain > Underground rivers** and edit the
starting authoring palette; definition overrides take precedence at world startup.

Changes apply at world startup to newly generated or regenerated chunks. Existing
blocks are not repainted. The resolved palette uses the existing painter, with no
additional face scans or noise samples.

## Ocean-floor materials

`rtg:surface` / `rtg:settings` exposes `/oceanFloor`, with four families: `warm`,
`lukewarm`, `temperate` and `cold`. Frozen oceans use `cold`. Deep and shallow
variants share their family's materials while retaining their existing pattern scales.
This treatment currently targets the nine vanilla ocean variants.

Each family has `sand`, `gravel` and `clay` roles. These names identify sediment
patterns, not required block types. Each role contains:

- `top`: material at the ocean floor.
- `filler`: material in the next two solid levels below the floor.
- `support`: solid replacement when a selected falling block has no solid block below.

The defaults for every family are:

| Role | Top | Filler | Support |
| --- | --- | --- | --- |
| sand | sand | sandstone | sandstone |
| gravel | gravel | gravel | stone |
| clay | clay | clay | stone |

All IDs in this table use the `minecraft:` namespace. Warm oceans select only the
sand role; lukewarm and cold oceans select sand/gravel; temperate oceans also use
clay. Unused roles remain available in the document but do not affect that family.

For example, patch `/oceanFloor/warm/sand` with:

```json
{
  "top": "minecraft:red_sand",
  "filler": "minecraft:red_sandstone",
  "support": "minecraft:red_sandstone"
}
```

See the [ocean-floor example pack](../examples/packs/ocean-floor-materials).
Patch existing roles to preserve their other fields. Replacing a complete material
requires `top`; omitted `filler` uses that top and omitted `support` uses stone.
Missing families or roles restore their built-in defaults. Old saved settings omit
this optional group and retain exactly the original materials.

Materials use registered block IDs and their default states. Air, fluids and blocks
with block entities are rejected. Support must also be solid and non-falling.
Installed mod blocks can be used. Choose terrain-appropriate top/filler blocks:
this is not a feature-placement system for plants or other attachment-dependent blocks.
Invalid values or unknown fields reject the whole definition transaction.

These controls change materials only. Sediment thresholds, noise sampling, depth,
wet-column checks and biome scope are unchanged. A change takes effect after world
startup in newly generated or regenerated chunks. It does not repaint existing
terrain or change vegetation brushes; those may require their own substrate changes.
Workbench has no dedicated ocean material editor yet; existing Workbench edits
preserve this optional group when present in saved settings.

## Terrestrial surface modes

In Workbench, open **Biome > Surface** and cycle the mode. In a definition pack,
set `mode` on the treatment at `/ground/features/<biome ID>/treatment` in
`rtg:surface` / `rtg:settings`.

| Mode | Behaviour |
| --- | --- |
| `INHERIT` | Use the native surface. This is the default when the treatment is absent. |
| `EXTEND` | Keep native layers, allow rock mixes on eligible base stone and apply ground mixes before decorations. |
| `REPLACE` | Control the top, filler, mixes, slope cover, strata, rock and snow cover together. |

Switching to Inherit keeps stored edits for later. Adding a base or a mix alone
does not activate it. Initial snowfall, stepped snow and water policies have
separate controls. See the [surface defaults](reference/definitions/surface/settings.json)
for examples of complete treatments.

### Choosing where a rule applies

Ground mixes live at `/ground/biomes/<biome ID>`. The base top, filler and depth
live at `/ground/base/<biome ID>`. Rock mixes live in the treatment's `rock.mixes`
list. Use the biome of the block being painted. An adjacent water or cave biome
can differ from the biome displayed at player height.

Read each list in order. The first enabled rule that passes its target and
distribution checks and supplies a usable material wins. `SELECTED` matches
the block IDs in `ground`. `BASE` targets the base surface or rock. In Extend,
a ground rule using `BASE` needs a configured top matching the actual block.
`ANY` still respects eligibility checks, including the base-stone restriction
on Extend rock mixes.

| `terrain.distribution` | How a rule qualifies |
| --- | --- |
| `NOISE` | Uses patch noise alone. Stored terrain conditions are inactive. |
| `TERRAIN` | All limits must pass. The weighted preference score must reach `minimumSuitability`. With no positive weights, all eligible columns pass. |
| `NOISE_AND_TERRAIN` | Limits still apply. Preferences shift the patch boundary according to `influence`. Even at full influence the pattern retains noise. |

Both `minimumSuitability` and `influence` default to 0.5. Pack values are fractions
from 0 to 1. Workbench displays percentages. A suitability of 0.75 is a score
threshold and does not guarantee 75% coverage.

| Condition | Units and interpretation |
| --- | --- |
| `ELEVATION` | Blocks at absolute Y or relative to sea level with `relativeToSea`. |
| `LOCAL_SLOPE`, `BROAD_SLOPE` | Degrees from 0 to 90. Broad slope describes the surrounding hillside. |
| `SHELTER` | Blocks. Negative values indicate exposed ridges and positive values indicate sheltered ground. |
| `ENCLOSURE` | Blocks. Higher values favour rising terrain on at least three sides, sampled 64 blocks away. |
| `RIVER_INFLUENCE`, `VALLEY_INFLUENCE`, `LAKE_INFLUENCE` | Fractions from 0 to 1 for the channel, wider valley and lake signals respectively. These are terrain signals, not distances to water. |

Each condition accepts inclusive `minimum` and `maximum` limits, a preference,
or both. Only elevation accepts a sea-level reference. For `HIGHER`, set
`start < full`. For `LOWER`, set `start > full`. For `RANGE`, use
`start < full <= upperFull < end`. The middle interval receives full strength.
A weight of zero disables that preference and preserves the limits.

For example, this `terrain` object keeps patches off gentle ground and favours
sheltered slopes. The existing rule still supplies its material and patch noise.

```json
{
  "distribution": "NOISE_AND_TERRAIN",
  "conditions": {
    "BROAD_SLOPE": { "minimum": 12, "relativeToSea": false },
    "SHELTER": {
      "relativeToSea": false,
      "preference": { "direction": "HIGHER", "start": 0, "full": 8, "weight": 1 }
    }
  },
  "influence": 0.5,
  "minimumSuitability": 0.5
}
```

### Materials, depth and exposure

A mix's optional `palette` chooses materials within the accepted region.
Use a `primaryWeight` and one to fifteen `alternatives`, each with a block ID
and a weight. Weights are relative integers from 1 to 100. The palette's
`scale` ranges from 1 to 256 blocks. Keep the rule ID stable to retain its
material pattern. Local proportions can vary.

An empty mix filler inherits the biome filler. Depth -1 inherits the depth,
0 disables filling and 1 to 16 specifies the number of blocks below the top.
Extend preserves existing filler by default. An override stops at the first
ineligible block. Use `eligibleFiller` to allow additional materials.

In Replace, slope cover exposes the underlying rock or strata. For cover
thresholds and variation authored in degrees, set `cover.degrees` to true.
The separate snow cover can still cover exposed rock up to its own maximum
slope. Use a fixed or climate-driven snowline, a snow depth of 1 to 6 blocks
and a maximum slope of 0 to 85 degrees. Terrain-only distribution uses
suitability. Noise-based modes also support coverage, patch and detail controls.
Initial snow layers and stepped snow remain separate.

Underwater reach defaults to zero. In Replace, `treatment.underwater.reach`
allows 0 to 16 blocks of water above a bed. Enable `mixes` and `filler`
independently. `terrestrialFirst` selects terrestrial priority over ordinary
inland bed treatment. Explicit bed policies take precedence and ocean floors
retain their separate treatment.

When updating an older alpha pack, move legacy rock settings into each biome's
treatment and choose a mode explicitly. Retired rock settings have no automatic
conversion. See [rock controls](ROCK_SURFACE_CONTROLS.md) for a patch example.

## Badlands strata

Badlands, Eroded Badlands and Wooded Badlands each use the standard per-biome
settings in `rtg:surface` / `rtg:settings`. Their default beds share the same
17 layers and 62-block repeat. Each biome can be edited independently in
Workbench or in a definition pack.

For Badlands, edit the following paths. Substitute `minecraft:eroded_badlands`
or `minecraft:wooded_badlands` for the other two biomes.

| Path | Purpose |
| --- | --- |
| `/ground/features/minecraft:badlands/strata` | Ordered layers, displacement strength and scale, and height range |
| `/ground/features/minecraft:badlands/cover` | Slope threshold and variation in degrees, and an independent height range |
| `/ground/base/minecraft:badlands` | Top block, filler and depth |
| `/ground/biomes/minecraft:badlands` | Ordered surface mixes |

Both ranges start at sea level by default. Where slopes expose the underlying
beds, the cover and its mixes stop together. A displacement strength of zero
gives horizontal bands. With matching strength and scale the bands line up
across neighbouring faces.

`layers` is an ordered array of `{ "block": "minecraft:terracotta", "thickness": 7 }`
objects. Layers run in increasing Y order and repeat vertically, using the existing
broad displacement to align bands across opposing faces. They are not relative to
the mountain summit. Defaults reproduce the original 17 layers and 62-block cycle.
Replace the entire array to change its order or contents; entries have no stable
IDs for array-member paths. Between 1 and 64 layers are accepted, each 1-32 blocks
thick. Fractional thicknesses are rejected.

For example, replace `/ground/features/minecraft:badlands/strata/layers` with:

```json
[
  { "block": "minecraft:terracotta", "thickness": 8 },
  { "block": "minecraft:orange_terracotta", "thickness": 5 },
  { "block": "minecraft:white_terracotta", "thickness": 2 }
]
```

The [example pack](../examples/packs/badlands-strata) changes only Badlands.
Packs using the former `/badlandsStrata` and `/badlandsSlopes` paths need to
move their edits to the corresponding biome paths above. For old slope ratios,
convert the arctangent of the ratio to degrees and set `degrees` to `true`.
The default cover already uses degrees.

Changes apply to newly generated or regenerated chunks after world startup.

## Initial snowfall

In `rtg:surface` / `rtg:settings`, set `/ground/initialSnow/<biome ID>` to filter
the snow layers Minecraft places during generation. For example, to keep stone
and tuff bare in Grove, set `/ground/initialSnow/minecraft:grove` to

```json
{
  "mode": "EXCLUDED_BLOCKS",
  "blocks": ["minecraft:stone", "minecraft:tuff"]
}
```

- `VANILLA` leaves eligible layers alone. This is the default for an absent entry.
- `DISABLED` prevents all initial layers.
- `SNOW_BLOCKS_ONLY` permits layers only on `minecraft:snow_block`.
- `ALLOWED_BLOCKS` permits layers only on listed blocks. An empty list permits none.
- `EXCLUDED_BLOCKS` skips listed blocks. An empty list excludes nothing.

Use registered block IDs. Only the two list modes consult `blocks`. Vanilla
snow eligibility and the separate iceberg filter still apply. These settings
leave terrain snow cover, stepped snow, snow brushes, water freezing and later
weather unchanged.

The biome tag `rtg:initial_snow_on_snow_blocks` and the worldgen switch
`features.restrict_initial_jagged_peaks_snow` have been retired. Grove, Jagged
Peaks and Frozen Peaks now each specify `SNOW_BLOCKS_ONLY`. To reproduce the
old opt-out, set each to `{"mode":"VANILLA","blocks":[]}`. Apply changes to
freshly generated or regenerated chunks.
