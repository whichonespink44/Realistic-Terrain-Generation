# RTG alpha examples

These examples target Minecraft 26.2 and the API in this checkout. They are opt-in development examples,
not bundled defaults. Back up a world before changing its generation; changes affect new chunks after
restart. See [configuration](../docs/CONFIGURATION.md), [definition layering](../docs/DEFINITION_LAYERING.md)
and [decoration API](../docs/DECORATION_API.md) for the supported contracts.

## Data packs

Copy an example pack directory into a world's `datapacks` directory, keeping `pack.mcmeta` at the pack
root. Enable it and restart the world/server. For a new world, select packs during creation.

| Pack | Effect / dependency |
| --- | --- |
| `packs/placement` | Patch the existing steep woodland group's priority; no optional mods. |
| `packs/markers` | Change the azalea clue to a small coarse-dirt patch; underground roots remain native. |
| `packs/rock-controls` | Reduce Stony Peaks rock shading depth to four blocks and use basalt for stone in dark regions. |
| `packs/surface` | Change only the Badlands sand slope threshold. |
| `packs/regional-surface` | Replace rooted dirt with coarse dirt in Young Woodland. Elderwood keeps the Forest base. See [regional surfaces](../docs/DEFINITION_LAYERING.md#regional-surfaces). |
| `packs/native-attachments` | Attach the native sunflower placed feature to Forest, retaining its modifiers. |
| `packs/native-configured` | Attach configured sunflowers to Birch Forest with an explicit modifier pipeline. |
| `packs/native-features` | Admit Forest's already-registered native flower placed feature without repeating modifiers. |
| `packs/rock-piles` | Add a custom two-block rock pile brush to Forest's base recipe. Requires the example mod below. |
| `packs/rock-piles-higher` | Load above `rock-piles` to replace its height with three. |
| `packs/rock-piles-remove` | Load above both rock pile packs to remove that brush. |

The three rock pile packs deliberately use the same definition-resource path: RTG reads all visible copies
in pack order. Their stable brush ID makes the edits independent of other Forest brushes. Loading a
replace/remove pack without its lower-priority add is invalid and logs a rejected transaction.
Missing the example mod likewise rejects the custom-brush transaction instead of guessing a replacement.
These examples do not change the user's normal config. Use `biome_exclusions` in `worldgen.json5` for a
global biome exclusion; changing one placement group alone need not remove that biome from every region.

## Java example mod

`api/src/main/java/example/rtg/RockPileDecorations.java` registers an immutable, typed custom brush.
`ForestPlacement.java` demonstrates adding RTG placement eligibility for an existing vanilla biome.
The accompanying `fabric.mod.json` declares both supported entrypoints. Its namespace is `rtg_example`.

Build from the RTG repository root with Java 25:

```text
gradlew.bat apiExampleJar
```

The separate example JAR is written under `fabric/build/examples`. Install it alongside the matching RTG build
and Fabric dependencies in a test instance. Add `packs/rock-piles` to see the custom brush. The placement
contributor also changes woodland eligibility wherever its conditions win; it is not part of RTG defaults.
To adapt this into your own mod, compile against RTG, copy the source into your mod and replace the
namespace/metadata. No separate published Maven coordinate is promised by this alpha example.

The source compiles as part of RTG's isolated tests. Smoke tests execute the public rock pile implementation
under the test host's namespace and resolve the pack transactions. The additional
`-PapiExampleIntegration` smoke run loads the separately built example JAR as `rtg_example`, exercising
its real entrypoints and validating the unmodified pack files. Without that option, the fixture substitutes
only the registered custom type namespace. Both modes compile the placement contributor. RTG's normal and sources JARs exclude these examples
and test fixtures; the explicit `apiExampleJar` task is the only example distribution artifact.
