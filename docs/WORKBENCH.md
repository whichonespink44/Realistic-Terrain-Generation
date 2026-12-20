# Workbench development

Workbench is RTG's development-only authoring tool. Its source lives alongside RTG, but its classes are not included in the normal RTG JAR. There is no standalone installation workflow.

## Setup and launches

Use Java 25 and import the root Gradle project. Create an empty `.workbench` file in the project root, then refresh Gradle. The marker is local and ignored by Git. Removing it and refreshing removes only the generated Workbench configurations.

| IntelliJ configuration | Game directory |
| --- | --- |
| RTG (Fabric) | run-fabric |
| RTG (NeoForge) | run-neoforge |
| RTG (Forge) | run-forge |
| RTG + Workbench (Fabric) | run-fabric-workbench |
| RTG + Workbench (NeoForge) | run-neoforge-workbench |
| RTG + Workbench (Forge) | run-forge-workbench |

A fresh checkout offers only the three plain RTG launches. The other three require the marker. Build/check includes Workbench when enabled. Use the root `buildRuntime` task to build and check the runtime artifacts with Workbench disabled, without removing the marker. For automation, `-Pworkbench=true` includes its projects without creating the marker; `-Pworkbench=false` checks the RTG-only build. CLI opt-in does not add authoring IDE entries.

If a stale authoring profile remains after removing the marker, refresh Gradle. Launching it while Workbench is disabled stops before Minecraft starts and explains how to enable Workbench or select a plain RTG profile. Do not combine authoring flags with `-PruntimeOnly`.

Use disposable authoring worlds. Workbench's Apply & Reload operation regenerates the Overworld and is not appropriate for valuable player worlds. Launchers never move an existing world automatically. Back up and copy older authoring instances into the corresponding directory with Minecraft closed; retain originals until verified.

Specialised launches remain in the Gradle authoring group: `runWorkbenchBopFabric`, `runWorkbenchBopNeoForge`, `runWorkbenchBopForge`, `runWorkbenchPromenade`, `runWorkbenchTerrestria`, and `runWorkbenchWilderWild`. These profiles use pinned optional dependencies and report missing files explicitly. Supply these files before launching:

| Profile | Local dependencies |
| --- | --- |
| BOP Fabric | `tmp/bop-integration/mods`: BiomesOPlenty-fabric-26.2-26.2.0.0.28.jar, GlitchCore-fabric-26.2-26.2.0.0.0.jar, TerraBlender-fabric-26.2-26.2.0.0.2.jar |
| BOP NeoForge | `tmp/multiloader/neoforge-bop/mods`: the equivalent NeoForge versions of those three JARs |
| BOP Forge | Resolved by Gradle; `bopTestJarsDir` can supply the pinned JARs locally |
| Promenade | `tmp/biome-audit/promenade-5.6.0.jar` |
| Terrestria | `tmp/biome-audit/terrestria-8.1.1.jar` |
| Wilder Wild | `tmp/biome-audit/WilderWild-4.3.3-mc26.2-fabric.jar` and `FrozenLib-3.0.3-mc26.2-fabric.jar` in the same directory |

These dependency directories are ignored and are not needed by normal builds. Runtime-only integration checks remain separate.

## Opening the panel

Launch an **RTG + Workbench** profile and enter a disposable singleplayer RTG world. While in the Overworld, press **F7** or run **`/rtgworkbench`** to open the authoring panel.

## Terrain preparation

Open **World > Performance** and select **Terrain preparation**. This setting applies
to all RTG worlds on this installation. It saves immediately, independently of Apply
and Discard. Leave the world and open it again to switch modes. You can keep existing
chunks. **Apply & Reload** regenerates the Overworld and is unnecessary for this setting.

A dedicated server uses its own `config/rtg/performance.json5`. Restart the server
after editing the file. The server log reports the active mode at startup.

```json
{
  "terrain_preparation": "aggressive"
}
```

| Value | Behaviour |
| --- | --- |
| `aggressive` (default) | Uses the world climate sampler during biome selection where terrain blending is empty. Defers chunk preparation and also releases the cached terrain calculations after carving. |
| `optimised` | Keeps the normal biome selection path and releases the cached calculations after carving. |
| `standard` | Leaves preparation and cache lifetime unchanged. |

If a mod that changes biome selection appears to have no effect, try Optimised.
Aggressive can skip code injected into the original biome generation method.
If the problem persists, try Standard. Compare fresh chunks at the same coordinates
in separate test worlds with the same seed and settings. Switching modes cannot
correct previously saved biomes or prevent a mixin loading failure.

## Authoring a surface

Open **Biome > Surface** and select the biome to edit. Use Extend to add patches
to the existing terrain or Replace to control the entire terrestrial treatment.
The **Inherit** surface mode uses the native surface and keeps your edits available.
On a variant, **Inherit entire surface** instead follows the biome base. For example,
Elderwood inherits Forest's Extend treatment, so it can still have podzol patches.

For example, to put two kinds of dirt in the same patches, add a coarse dirt
surface mix targeting grass blocks. Select **Noise + Terrain**, set a minimum
broad slope to keep flatter ground clear, and adjust the patch scale until the
outline looks right. Then add rooted dirt to that mix's material palette. Give
coarse dirt weight 60 and rooted dirt weight 40. Adjust the palette scale to
change the size of the rooted dirt patches inside the original outline.

Use **Move rule up** and **Move rule down** to change priority. Duplicate a rule to edit
a separate copy. **Copy surface or section** transfers settings to the selected
biome. Check the destination's ground blocks and height limits before applying.
Water, stepped snow and decorations have separate controls.

See [terrestrial surface modes and rules](DEFINITION_LAYERING.md#terrestrial-surface-modes)
for units, precedence and pack examples. Use a disposable world to review new
settings with Apply & Reload.

## Editing source defaults

Workbench starts from the current source defaults in your checkout. Edits stay in memory while you
navigate between editor screens.

- **Apply** validates and saves edits into source resources and updates verification checksums. It keeps
  Workbench open without reloading the world.
- **Apply & Reload** saves the same changes, then regenerates and reopens the disposable testing world.
  It resets every Overworld chunk; do not use an authoring world for builds you need to preserve.

When saved settings differ from the world's applied settings, Workbench displays
“Changes saved. Reload to update the world.” Apply & Reload remains available with no unsaved edits.

Closing with unapplied edits offers **Apply**, **Discard** or **Cancel**. Apply saves and closes without
reloading. Discard drops only edits made since the last Apply; it does not revert saved source defaults.
Cancel returns to the editor with edits intact. Closing after Apply does not prompt again.

There is no separate saved-draft or
promotion workflow. Old seed-based draft files and their recovery mirrors are left untouched, but are
not loaded automatically. Older world snapshots do not replace source defaults when opening the editor.
If source defaults change externally during editing, Apply stops rather than overwriting them. Discard
and reopen to load the latest source values before making the edit again.

Review the Git diff after Apply, run the relevant checks and commit normally. Contributors should
include only their intended source changes in a pull request. Experiments are ordinary uncommitted
changes: correct them in Workbench or revert them through Git. Reopen Workbench after reverting so it
loads the latest source values. Neither Apply nor closing the editor commits or pushes anything.

Apply & Reload regenerates the testing world's data pack without rebuilding the running mod. Build RTG to
package the updated defaults in a distributable JAR. Refresh generated definition documentation with
`gradlew.bat updateDefinitionReference` before the final build when defaults affect that reference.

The live colour overlay uses Save to return its changes to the in-memory editor. This does not write
source defaults by itself. Apply in Workbench saves them to source; Apply & Reload also updates the world. Presets, waypoints and editor preferences remain local utilities. Save shared names intentionally
updates tracked tree names and should also be reviewed through Git.

Source writes retain validation, conflict checks, recovery copies and rollback. Recovery journals are
stored under ignored `tmp/defaults-promotion-*` directories. If world reload fails after the source save
succeeds, those source edits remain available for review in Git; retry the reload after resolving its
reported error. Do not restore recovery files over newer edits blindly.

## Regenerating exports after source-level changes

For changes to terrain templates or Java builders, run from the checkout root with Minecraft closed:

```powershell
.\gradlew.bat regenerateDefaults
```

This works with Workbench enabled or disabled. It compiles the generator/tool and rebuilds all resources emitted by the Workbench exporter from
`common/src/main/resources/data/rtg/baseline_v1/approved_settings.json` and the current source templates
under `common/src/main/resources/terrain-baseline`. It reconstructs `gradle/approved-defaults.json`
from the complete export, even if the old manifest is missing, empty, invalid or stale. Ordinary
builds still verify the manifest; they do not regenerate it automatically.

A full regeneration can change checked-in exports even without a settings change when they differ
from the current builders. Review those differences as terrain changes, not just checksum maintenance.

Use the settings snapshot, terrain templates and Java builders as inputs. Direct edits to generated
outputs are replaced by this command. Equivalent JSON retains its existing formatting. Unrelated and
unreferenced resources are not deleted, and the frozen templates are not rewritten. Recovery copies
and a file journal are saved under `tmp/defaults-regeneration-*` before source replacements.

This is separate from normal authoring: Apply remains incremental, and Apply & Reload still regenerates
the disposable testing world. Regeneration does not change the settings snapshot, worlds, presets,
waypoints or unsaved in-memory edits. Close Minecraft first so those edits can be applied or discarded
and the next launch uses the rebuilt resources. To see the result in an existing disposable world,
relaunch and use Apply & Reload (which resets every Overworld chunk).

Review the Git diff, then run `.\gradlew.bat verifyApprovedDefaults`.
When affected, update the definition reference with `.\gradlew.bat updateDefinitionReference` as usual.
The command does not commit, push, launch Minecraft or change a running game's classpath.

The `:common:verifyDefaultsRegeneration` check also rebuilds an untouched copy of the source resources
and requires the first run to leave every resource and manifest byte unchanged. This catches stale
checked-in exports that checksum verification alone cannot detect. After changing generation builders,
regenerate and review their outputs together before committing.

## Regional biome variants

In **Biome > Regional variants**, select a variant for Surface and Decorations. You can manage variants
even when the biome has no decorations. **Open surface** takes you to the selected variant.
In Surface, check the heading before editing. **Biome base** changes shared defaults. Choose the named variant tab
to edit just that variant. Changing a simple value creates its override automatically.
For collections such as surface mixes, choose **Override all mixes** before editing the list.

**Manage overrides** shows each setting's source and effective value. Select a setting to compare it
with the biome base. **Inherit from base** keeps your saved value. **Restore override** brings it back.
**Inherit entire surface** pauses all overrides, preserving individual switches across Apply & Reload.
**Customise surface** resumes them. Reset copies current base values into saved overrides. Clear
removes saved values and returns to inheritance. Both actions require confirmation.

In **Biome > Decorations**, choose **Biome base** to edit the brushes shared by inheriting variants.
On a variant tab, **Override entire recipe** starts an independent
copy of the entire base recipe, or restores a saved override. **Inherit brushes** follows future
base edits while preserving the override through Apply & Reload. An empty override places no brushes.

Choose **Add variant** or **Duplicate variant**, enter the initial name and choose **Review ID**.
Workbench suggests a namespaced ID such as `rtg:young_woodland` and adds a numeric suffix if needed.
You can edit the suggestion before choosing **Create variant**. The ID must be unique in that biome.
Subsequent display name edits keep the ID and its generation seeds unchanged.

New variants inherit the base. Duplicates retain inheritance choices and saved brushes and surfaces.
Use **Rename ID** to move those settings to a new ID. This can move territories and decorations.
Update references in external packs separately.
New and duplicated variants start at zero weight. Copying into a non-empty recipe and deleting variants require confirmation.
Native feature controls and generation order remain shared by the biome.

**Assignment weight** is relative, not a percentage of land area. The slider spans 0-100; weights of
70 and 30 give those relative chances when regions choose their owners. Zero excludes a variant,
but at least one must have positive weight. Names are display labels; stable IDs identify variants.
The selected variant is remembered per biome in the profile's `config/rtg/workbench/view.json`,
including across Apply & Reload. If it has been removed, the editor selects the first remaining variant.

To author one variant in isolation, set its weight positive and the others to zero, then use
**Apply & Reload** in a disposable world. A single eligible variant supplies the surface and
decorations throughout the biome. This also works in single-biome RTG worlds. Restore the intended weights before testing
transitions or sharing the authored defaults. Workbench saves these weights in the regional definitions.
Apply alone leaves existing chunks unchanged.

In the **Biome Map > Variants** tab, choose the biome to inspect. Solid colours indicate pure areas;
blended colours indicate mixtures. Hover for region identity and local variant proportions. The legend
pages through larger variant sets. This is a prediction from applied settings, not a scan of existing
terrain. Several variants can share one surface. The map shows their proportions even where
the ground looks identical. Unapplied edits and previously generated chunks can differ from the map.

Region size and blending are player generation settings, described in [configuration](CONFIGURATION.md#regional-biomes).
Surface and recipe variants share territories. In **Surface defaults**, set the patch scale in blocks
for surface transitions. **Regional variants** can override it per biome. Larger values produce
broader patches within the transition without changing territory size or width of the transition.
Stepped snow, inland water policies and native features remain shared by the biome.

## Layer Cover snow coverage

Layer Cover has two modes. **Scattered patches** retains the original attempts, scatter and layer-thickness controls. **Coverage** checks every column of the current chunk once after decoration and adds one snow layer to eligible empty ground, including beneath leaves. It preserves existing snow thickness, plants and occupied blocks, and stops ground searches at solid roofs, timber and rocks. Structure-piece bounds are protected.

**Snow coverage** ranges from 0 (none) to 1 (all eligible positions). Intermediate values select a smooth noise pattern; the value is not an exact area percentage. **Coverage patch scale** controls the size of snowy and bare patches in blocks. Larger values create broader patches. Coverage uses the brush's existing patch seed, including regional variant identity.

Coverage mode ignores attempts, scatter, patch strength and layer-thickness controls; these settings are retained when switching back. Biome and regional selection, placement filters, bank targets and water-edge restrictions remain active. A positive snow material weight is required. The brush runs after vegetation so plants placed later in the recipe are also preserved. Ground must pass the biome's normal snow eligibility and block survival checks.

Coverage changes initial generation only. Vanilla weather and exposed-ground snowfall remain unchanged, so a skipped position in a clearing can still receive vanilla snow. Existing chunks are not revisited. Other snow mods may require additional compatibility testing.

## Inspecting deposits

In a disposable world, fly to the centre of the deposit and run
`/rtg excavate 60 minecraft:powder_snow`. This permanently clears other blocks
inside a 60-block sphere centred on your starting block, including blocks below
your feet. There is no undo. Use creative flight or spectator mode.

The command requires game master permissions, a radius of 1–128 and one registered
block ID. It keeps every state of that block. The entire sphere must be loaded.
Stay nearby until the completion message. Leaving or unloading chunks can stop
the job partway through. Normal updates such as flowing water can change the area
afterwards.
