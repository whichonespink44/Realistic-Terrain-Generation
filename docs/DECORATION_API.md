# Decoration API

This guide is for addon authors and contributors extending RTG's decoration system. The public Java API
lives in `com.whichonespink.rtg.api.decoration` and is included in RTG. There's no separate API artifact
or extra library dependency for this API. RTG's normal dependencies, including PinkLib, still apply.
Compile against the RTG and Minecraft versions you're targeting. Internal classes aren't supported API,
and API compatibility isn't guaranteed between alpha releases. This API doesn't provide custom terrain hooks.

## Choosing an integration route

| Goal | Integration |
| --- | --- |
| Admit or suppress a native feature already present in a biome | Edit the recipe's `overrides` map using placed-feature IDs. This doesn't attach new features. |
| Add an existing placed feature, or a configured feature with your own placement modifiers | Add a native feature attachment through definitions. No custom Java decorator is needed. |
| Implement new decoration behaviour | Register a custom Java decoration type, then reference it from a biome recipe. |

A configured feature supplies behaviour and configuration. A placed feature combines it with count,
height, rarity, biome and other placement modifiers. Use a placed-feature reference to retain an existing
pipeline. Use a configured-feature reference when you intend to supply those modifiers yourself.

## Registering a custom decoration

Implement `DecorationContributor` and register it under `rtg-decorations` in your loader's metadata.
The contributor and decoration implementation can be shared between loaders.

### Fabric

Add an entry to the `entrypoints` object in `fabric.mod.json`:

```json
{
  "entrypoints": {
    "rtg-decorations": ["example.rtg.RockPileDecorations"]
  }
}
```

### NeoForge

Add the contributor to your mod's properties in `META-INF/neoforge.mods.toml`. Replace `rtg_example`
with your mod ID:

```toml
[modproperties.rtg_example]
rtg-decorations = ["example.rtg.RockPileDecorations"]
```

NeoForge contributors must have a public no-argument constructor. RTG creates the contributor from its
class name. These snippets are additions to your mod metadata, not complete mod descriptors.

### Registration rules

Declare one decoration contributor per mod. RTG invokes contributors in ascending mod-ID order during
initialization, before recipes are loaded. Call `DecorationRegistrar.register(id, codec, factory)` only
inside that callback and on its calling thread. IDs must use your mod's namespace.

Duplicate types, collisions with built-in brush types, foreign namespaces, multiple contributors for one
mod and late registration are errors. There can be at most 1,024 registered custom types overall.
Registration failures stop initialization. The completed type map is immutable.

## Settings and recipe integration

Registration makes a type available. It doesn't add that decoration to any biome.

The [rock pile implementation](../examples/api/src/main/java/example/rtg/RockPileDecorations.java) demonstrates
this workflow:

1. Register `rtg_example:rock_pile` with a codec accepting a `height` from 1 to 3 and a factory creating the decoration.
2. Declare the contributor in the loader metadata shown above.
3. Add a brush referencing that type to a biome recipe through a definition transaction.
4. Open an RTG world with the addon and definition pack enabled.

The [rock pile definition pack](../examples/packs/rock-piles/data/rtg_example/rtg/definitions/example.json)
edits Forest's base recipe. Original Forest inherits the rock piles. Young Woodland keeps its own
brush list. The pack adds the following brush.

```json
{
  "id": "rtg_example:rock_pile",
  "name": "Example rock piles",
  "type": "rtg_example:rock_pile",
  "enabled": true,
  "distribution": {
    "attempts": 1.0,
    "patchScale": 64.0,
    "patchStrength": 0.0
  },
  "settings": {
    "height": 2
  }
}
```

The brush's `id` identifies this recipe entry. Its `type` selects the registered implementation, so
several entries can use the same type with different settings. Keep brush IDs stable because they also
affect decoration seeds.

Recipes use the `rtg:decoration` definition type and `rtg:settings` definition ID. Distribution accepts
`attempts` from 0 to 32, including fractional values, `patchScale` from 8 to 512 and `patchStrength` from
0 to 1. Optional `target` and anchor `filters` use the same rules as built-in brushes. Brush order and
`vanillaFirst` control execution order. Custom types don't introduce another native feature pass.

### Codecs and factories

The codec reads the brush's `settings` object. Validate ranges, use explicit defaults and produce
immutable settings. Don't silently clamp invalid input. Settings must encode back to an object schema
that preserves supplied fields and list entries. RTG rejects fields discarded by the codec roundtrip.

The factory creates a `CustomDecoration` per decoded brush, not per placement attempt. Definition
validation can decode a brush more than once. Codecs and factories mustn't perform I/O, consume generation
randomness or register types. Don't capture worlds or mutable per-world state.

`CustomDecoration.validate(RegistryAccess)` runs during world definition validation. Use it to reject
missing registry references. Don't retain the registry access or mutate registries.

## Placement contract

Implement `boolean place(DecorationContext context)`. Instances can be called concurrently by worldgen
threads and shared between biome entries. Keep them immutable and thread-safe.

The context exposes the anchor through `origin()`, the biome ID through `biome()`, and a random generator
through `random()`. Use that supplied generator. RTG seeds each brush's stream from the world seed,
biome, brush ID and chunk, independently of native generation. In legacy/single-eligible-variant
recipes, random calls can affect later attempts of the same brush. With multiple eligible regional
variants, streams also include variant identity, and object randomness is separate from regional
acceptance. Don't retain the generator or context after returning.

### Block access

Use `contains(position)` to check access, `block(position)` to read and `setBlock(position, state)` to
queue a write. Access is restricted to:

- The anchor's chunk in the horizontal plane.
- At most 32 blocks above or below the anchor.
- Positions within world height and available chunks.
- At most 4,096 explicit block reads and 4,096 write calls per attempt.

Repeated accesses still count towards those limits. Writes also inspect the existing target.
Out-of-bounds access throws and doesn't request neighbouring chunk generation. Context methods reject
access from another thread or after the callback has returned. These restrictions aren't a sandbox or
CPU timeout. Decorations are trusted mod code and must use bounded loops.

### Buffered writes and failures

Reads see pending writes. Writes commit in insertion order. Writing the same position again replaces its
pending state without changing its original position in that order.

Returning `false`, or throwing before commit, discards all buffered writes. Returning `true` asks RTG to
commit them with worldgen flag 2. A failed underlying commit is fatal and can leave earlier writes in
place. There isn't a whole-chunk rollback.

Block-entity targets and replacement states aren't supported. The context doesn't provide entity
spawning, fluid tick scheduling or neighbour updates. Choose suitable blocks and check support and
occupancy yourself. Runtime exceptions report the decoration type, brush ID, biome and position, and
stop generation instead of silently skipping a broken decorator.

## Native feature attachments

Attachments use Minecraft's native placement pipeline. They don't execute through `DecorationContext`
and aren't subject to its chunk footprint, buffered-write or block-entity restrictions.

The `rtg:native_features` definition type, with definition ID `rtg:settings`, contains an `attachments`
list that's empty by default. Add, patch, replace or remove entries through definition transactions.
Each entry needs a unique namespaced `id`, an existing `biome`, a decoration `step` and one reference form.

### Placed-feature reference

This retains the registered feature object and all its placement modifiers:

```json
{
  "id": "example:forest_sunflowers",
  "biome": "minecraft:forest",
  "step": "vegetal_decoration",
  "placedFeature": "minecraft:patch_sunflower"
}
```

### Configured-feature reference

This requires explicit placement modifiers, including exactly one biome filter:

```json
{
  "id": "example:birch_sunflowers",
  "biome": "minecraft:birch_forest",
  "step": "vegetal_decoration",
  "configuredFeature": "minecraft:sunflower",
  "placement": [
    { "type": "minecraft:count", "count": 1 },
    { "type": "minecraft:in_square" },
    { "type": "minecraft:heightmap", "heightmap": "MOTION_BLOCKING" },
    { "type": "minecraft:biome" }
  ]
}
```

Modifiers use Minecraft's registered codecs. RTG doesn't invent a default frequency or height, replace
native filters or impose a separate footprint on native scattering.

### Admission and duplication

Attachments still pass through recipe filtering and normal configuration suppression. Use the recipe's
`overrides` entry to explicitly admit the feature. Its policy key is the registered placed-feature ID,
or `rtg:attached/<namespace>/<path>` for a configured reference. The configured example above uses
`rtg:attached/example/birch_sunflowers`. Admission can't bypass configuration suppression or another
mod's cancellation.

Entries are addressed by stable IDs, such as `/attachments/@example:forest_sunflowers`. Removing an
attachment removes RTG's addition, not an independently registered native feature. Use recipe filtering
to suppress that feature. Attachments targeting biomes excluded from RTG placement remain dormant.
They don't make those biomes eligible for generation.

Referencing a feature already present at that stage doesn't add it again. Sharing a placed feature
between biomes retains one scheduling index and Minecraft's per-chunk deduplication. Duplicate entries
within a biome, conflicting stages and overlapping configured content are rejected. The overlap check
includes nested configured features and conservatively rejects additional wrappers for content already
present in the biome. Don't also recreate an attached feature as a custom brush. RTG can't inspect
arbitrary Java behaviour for duplicate generation.

### Ordering and limits

Attachments compile once at world startup and extend only the RTG Overworld generator's settings.
They don't mutate shared biome registry objects or alter vanilla worlds and other dimensions. Empty
attachments preserve the original settings and ordering. No extra decoration pass is introduced.

Existing native feature indices stay unchanged. References to existing features reuse their indices.
New features append in attachment-list order within their stage. A registered feature can't move from
its existing stage. Changing attachment order can change the seeds of newly attached features.

There can be at most 1,024 attachments overall, 64 per biome and 32 explicit modifiers per configured
reference. Missing registry IDs, unknown fields, duplicate content and invalid modifiers reject the
transaction. Only submit optional-mod references when their dependencies are available.

## Lifecycle, validation and examples

Use data packs or a `DefinitionContributor` to supply recipe and attachment edits. Java definition
contributors use the separate `rtg-definitions` key, through Fabric entrypoints or NeoForge mod properties
as shown for decoration registration above. Mod definitions resolve before data packs. Explicit normal
configuration policy takes precedence over those definitions.

Validation rejects a bad transaction as a whole, preserving earlier valid definitions. Broken baseline
definitions can prevent startup. Unknown custom types in active recipes are validation errors.
See [definition layering](DEFINITION_LAYERING.md) for transaction syntax and resolution rules.

Definitions are fixed for the world session. Restart the world or server after changing packs or code.
Existing generated chunks aren't redecorated.

The [public examples guide](../examples/README.md) includes build instructions and packs demonstrating
patching, addition, replacement, removal and pack priority. The packaged Java example currently targets
Fabric. The API is shared, but a NeoForge addon needs its own loader metadata.

For complete native-feature transactions, see the [placed-feature attachment pack](../examples/packs/native-attachments),
[configured-feature attachment pack](../examples/packs/native-configured) and
[existing-feature admission pack](../examples/packs/native-features).


### Surface formation overrides

Biome recipe `overrides` also supports individual stage-4 surface formations:

- `minecraft:ice_spikes`: `minecraft:ice_spike` and `minecraft:ice_patch`.
- `minecraft:desert`: `minecraft:desert_well`.
- `minecraft:frozen_ocean` and `minecraft:deep_frozen_ocean`: `minecraft:blue_ice`.

These default to enabled when no override is present, independently of `suppressVanilla`
and `suppressAll`. Workbench exposes them under Inherited decorations, in Surface formations.
Bulk decoration actions preserve their explicit selections. Other stage-4 features remain
outside this policy. These controls do not change iceberg generation or registered structures.


Tree brushes can explicitly select solid ground blocks or block tags in their placement filter,
including packed ice. These selections extend the buffered generators' ground acceptance and
root embedding; an empty selection retains the normal species rules. Air, fluids, replaceable
blocks and block entities are not authorised as extra tree ground. Existing clearance, biome,
height and collision checks still apply. Selected packed/blue ice below the planting position
is treated as supporting ground by tree spacing; ice above it still counts as an obstruction.
Native registered tree features retain their own additional placement rules.


A tree wood-material override selecting `stripped_<family>_log` uses a registered
`stripped_<family>_wood` in the same namespace for all-bark treatment and exposed-base-end
coverage. Stripped stems similarly pair with stripped hyphae. Missing or unsuitable partners
fall back to the selected block. Selecting the wood/hyphae block itself retains that block
throughout; other overrides, such as ice or magma, remain single-material overrides.


Fallen-tree variants accept registered block materials, including stripped timber and non-log
blocks. Blocks with a pillar axis are oriented horizontally; other blocks use their default
state. Air, fluid-containing blocks and block entities are rejected. All segments still require
suitable ground, clearance, biome membership and block survival before the line is placed.

## Regional recipe format

Use `rtg:regions` / `rtg:settings` to define the ordered list of variants for a biome.
For example, the value at `biomes → minecraft:forest` could be

```json
[
  { "id": "example:mature", "name": "Mature woodland", "weight": 70 },
  { "id": "example:young", "name": "Young woodland", "weight": 30 }
]
```

Recipe-book schema **4** stores the brushes separately in `rtg:decoration` / `rtg:settings`.
The biome's `brushes` list is the base. Each entry in the optional `variants` list stores a complete
replacement. A variant without an entry inherits the base. Here mature woodland inherits and young
woodland has an explicit empty override.

```json
{
  "suppressVanilla": true,
  "suppressAll": false,
  "overrides": {},
  "depositLimits": {},
  "vanillaFirst": false,
  "brushes": [],
  "variants": [
    { "id": "example:young", "inherit": false, "brushes": [] }
  ]
}
```

Populate the base list to decorate mature woodland. An empty override still places no RTG brushes.
Set `inherit` to true to use the current base while retaining saved brushes. Set it back to false to
restore them. Replacing or removing a variant leaves the biome base intact.

Each biome supports up to 64 variants, with unique namespaced IDs and up to 64 brushes per variant.
Brush IDs must be unique within a variant; duplicated recipes can retain the same brush IDs.
Weights are finite relative values from 0 to 1000000 in data, with zero excluding a variant and at
least one positive weight required. Workbench uses a practical 0-100 slider. Reordering variants
or renaming display labels leaves ownership unchanged. Changing an ID can reorder the weighted
choices and reseed decoration placement. Keep IDs stable once published. For example, Forest
uses `rtg:original_forest` and `rtg:young_woodland`. The first inherits the base and the second
has a saved recipe at `/biomes/minecraft:forest/variants/@rtg:young_woodland`.

Change weights and display names in the regional definition. Keep the IDs in both definitions
in sync when adding or removing recipes. Native feature policy, deposit limits and decoration
order remain biome-wide. Regional surface recipes and regional native-feature selection are not included.

Multiple eligible variants are blended at placement anchors using deterministic world-coordinate
weights, not chunk-wide recipe switches. An object uses one variant's recipe; its shape is not
interpolated between recipes. Shared brush lists and a single eligible variant bypass regional
sampling. Player distribution settings are documented in [configuration](CONFIGURATION.md#regional-biomes).
