# RTG: Deeper Oceans

An optional RTG addon for Minecraft 26.2, available for Fabric and NeoForge. Version 1.0.0-alpha.1 targets
RTG 8.0.0-alpha.1 through 8.x and requires PinkLib 0.3.0 or newer. Use the JAR matching your loader.

## Creating a world

Install RTG, PinkLib and the addon. When creating an RTG world, open **RTG Settings**, then **Deeper Oceans**.
Choose ocean depth and coastal shelf depth, press Done in both screens, then create the world.
Cancel discards changes to the screen you're leaving.

The defaults are 17 blocks deeper for oceans and 9 blocks deeper for shelves. Both sliders also support
normal RTG depth and shallower water. These adjust terrain height parameters, not water level or a guaranteed
depth at every location. Rivers and other settings aren't edited by the addon.

On a dedicated server, `config/rtg-deeper-oceans.json` supplies defaults for newly created RTG worlds:

```json
{
  "schemaVersion": 1,
  "oceanDepth": 17,
  "shelfDepth": 9
}
```

You can create this file before the first launch. Otherwise the addon writes these defaults when needed.
Positive values mean deeper, zero means normal and negative values mean shallower. Ocean adjustments range
from -23 to 57 and shelf adjustments from -13 to 35. Multiplayer clients don't need the addon.

## Existing worlds and removal

Choices are saved in each world's `rtg/addons/rtg_deeper_oceans.json`. Changing instance defaults won't alter
that world's choices. Installing the addon into an existing world without those choices has no effect.
There is no in-world editing screen.

Removing the addon stops its adjustments on the next full startup. New chunks use RTG's baseline, subject
to any other definition edits. The saved choices remain, so reinstalling restores them. Existing chunks
are never changed. Switching settings or removing/reinstalling can leave visible terrain transitions.

## Data-pack alternative

The matching ZIP works on both loaders and doesn't require the addon. Put it in the world's `datapacks`
folder and enable it, or add it during world creation. Restart the world/server after enabling or editing it.
A normal `/reload` doesn't replace RTG's running terrain definitions.

The pack patches `/coast` in the `rtg:settings` definition of type `rtg:terrain`. Its `oceanFloor: 10` and
`shelfHeight: 40` match the default addon on the current RTG baseline. These JSON values are absolute terrain
height parameters, unlike the addon's relative adjustments. Supported values are -30 to 50 for oceanFloor
and 14 to 62 for shelfHeight.

You can deliberately use this pack to change an existing world. Only newly generated chunks will change.
Removing the pack removes its edits after a full restart. Normally choose either the addon or the pack.
If both are enabled, the pack wins where they edit the same properties.

## Building and extending the example

Run `gradlew build` to build RTG, both separate addon JARs and the pack ZIP. Addon JARs are under
`examples/deeper-oceans/fabric/build/libs` and `examples/deeper-oceans/neoforge/build/libs`. The ZIP is under
`build/libs`. Nothing is automatically installed into a player profile.

The `common` module owns the settings, contribution and client editor. Fabric discovers the contributors
through entrypoints. NeoForge uses matching mod properties and a small mod marker. No addon classes are
bundled into RTG. The addon has its own version, independent of RTG's version.

`rtg-world-definitions` supplies `WorldDefinitionContributor`. RTG captures its JSON defaults only for a new
RTG Overworld, unless the creation screen already supplied choices. On later startup it supplies the saved
choices and a detached view of the baseline. The contributor submits ordinary definition transactions
before data packs. It isn't called for existing worlds without opt-in or non-RTG worlds.

The client-only `rtg-creation-settings` entrypoint supplies `CreationSettingsExtension` using the same provider
mod ID. The editor returns JSON only on confirmation. The RTG screen keeps the draft until its own Done is
pressed. The biome-source codec carries plain JSON strings, so reopening without the addon doesn't require
an addon codec or class. RTG rebuilds the baseline for worlds with saved addon choices before applying active
contributors, including after addon removal.

Keep saved choices versioned and validate them. Don't mutate the baseline or retain a world in a static
field. Compute adjustments from the supplied baseline on every startup. Don't write resolved terrain back
into an authoring baseline. RTG upgrades can change baseline terrain, so saved adjustments aren't a promise
of identical worlds across versions.

Run `gradlew test-deeper-oceans` for standalone checks and packaging. The optional
`test-deeper-oceans-fabric-server` and `test-deeper-oceans-neoforge-server` tasks exercise real dedicated-server
creation, reopen, removal, reinstallation and pack precedence in disposable directories under `build/run`.
They also check installing into old worlds and leaving vanilla worlds alone. They don't open clients.
Retained fixtures are removed by `clean`, not by a timer. Visual depth and creation-screen behaviour still
need in-game review on both loaders.
