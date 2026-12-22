# Realistic Terrain Generation

Realistic Terrain Generation (RTG) gives Minecraft's Overworld more varied landscapes, from winding rivers and forested hills to stepped badlands and mountain ranges. Terrain, biome placement, ground surfaces and decorations work together to give each landscape its own character.

RTG uses existing biomes and blocks. It doesn't add new blocks, items or mobs, and its world preset retains vanilla Nether and End generation.

## Choose your version

**RTG 8.x is the modern official RTG release line**, developed by WhichOnesPink for **Minecraft 26.2**, with **Fabric, NeoForge and Forge** support.

Playing an older Minecraft version? See [Legacy RTG](#legacy-rtg) for **1.7.10, 1.8.9, 1.10.2 and 1.12.2**. Their downloads, dependencies and installation instructions differ from modern RTG.

## Beta testing

**8.0.0-beta.1** is the first beta build for Minecraft 26.2. For testing, create a new world with the RTG preset.

**Coming from Alpha?** Back up your world and `config/rtg` before updating. Replace the old RTG
JAR in your `mods` folder and check the [requirements](#requirements). If you want to keep playing
an Alpha world, try Beta on a copy first. RTG leaves existing chunks in place. Newly generated
terrain, surfaces and vegetation may form visible boundaries at the edges of explored areas.

Forest and Windswept Hills now have regional ground treatments. For example, Young Woodland
can have patches of rooted dirt while Elderwood retains the podzol patches from Forest. Both are still
Minecraft Forest. [Regional biome settings](docs/CONFIGURATION.md#regional-biomes) control how
large these areas are and how widely they blend.

**Using a custom pack?** Check its [regional definitions and variant IDs](docs/DEFINITION_LAYERING.md#updating-older-alpha-packs)
and [rock settings](docs/DEFINITION_LAYERING.md#terrestrial-rock-and-snow) before loading the world.
RTG does not convert the old pack format automatically.

## Updating a world

Starting with the first stable 8.x release, patch updates preserve world generation under
matching conditions. A change to the major or minor number can introduce visible boundaries
between old and new chunks. A world can still load successfully even if generation changes.
For Minecraft upgrades, check the tested version pair in the release notes.
See [RTG versioning and world compatibility](docs/VERSIONING.md) for examples and limits.

## Requirements

Use **Minecraft 26.2** and **Java 25**. Choose one loader and install the corresponding RTG and PinkLib builds.

All three loaders require **PinkLib 0.3.2 or newer** as a separate download. Fabric also requires
**Fabric API** for Minecraft 26.2. We tested Beta 1 with PinkLib 0.3.2 on each loader.

| Loader | Minimum loader version | Tested with Beta 1 |
| --- | --- | --- |
| Fabric | 0.19.3 | 0.20.1 with Fabric API 0.161.0+26.2 |
| NeoForge | 26.2.0.90 | 26.2.0.95 |
| Forge | 65.1.3 (65.x) | 65.1.6 |

Install only the JAR for your loader. Files ending in `-sources.jar` are for developers.

```text
RTG-26.2-8.0.0-beta.1-fabric.jar
RTG-26.2-8.0.0-beta.1-neoforge.jar
RTG-26.2-8.0.0-beta.1-forge.jar
```

Modern Forge builds target Minecraft 26.2. The older Forge releases are listed under Legacy RTG.

## Installation and world creation

1. Install Fabric, NeoForge or Forge for Minecraft 26.2.
2. Put the matching RTG and PinkLib JARs in your instance's `mods` folder.
3. On Fabric, also install Fabric API.
4. Launch Minecraft and create a new world.
5. On the **World** tab, check that **World Type** is set to **RTG**. Choose **RTG Settings** to open **World Settings**, adjust the preset or layout, then select **Done**.

Forge may show an experimental settings warning when creating or reopening a world. If prompted
when reopening a save, choose **Create Backup and Load** to keep a backup.

RTG includes its terrain, biome and decoration settings. No authoring tools or additional world-generation packs are needed to use the supplied world preset.

Installing RTG doesn't automatically convert existing worlds. Select the RTG world type when creating the world you want to use.

## Dedicated servers

Install the matching loader, RTG, PinkLib and, on Fabric, Fabric API on the server. Before generating a new world, set this in `server.properties`:

```properties
level-type=rtg:rtg
```

Start the server once to create RTG's config files. To adjust its generation defaults before creating your intended world, stop the server, edit `config/rtg/worldgen.json5`, and start with a new world directory. Settings saved when a world is created aren't replaced simply by changing the defaults later.

### Generation presets and saved worlds

In **World Settings** during world creation, choose **Gameplay-friendly** (the default) or **Director's Cut**. Both use RTG terrain. Gameplay-friendly restores azalea trees, exposed sulfur springs, normal Trail Ruins, ruined portals and cave entrances. Director's Cut keeps the more restrictive surface treatment. Switching presets preserves world layout, regional biome size and blending, per-biome overrides, biome colours and addon settings.

Use `/rtg config` to edit **New World Defaults** or **Current World**. Current-world changes require reopening the world or restarting the server and affect newly generated chunks only. Individual edits can produce a **Custom** preset. Reset returns that section to the shipped Gameplay-friendly values.

Server operators with RTG installed on their client can edit Current World settings through the same screen; other players can view them. Server owners can also stop the server and edit `<world>/rtg/generation.json5` directly. Re-create copies the original world's saved settings, including changes pending a restart. Existing configuration files keep their explicit choices when upgrading.

### Do players need RTG installed?

**RTG can run on the server only.** Players don't need RTG or PinkLib on their clients to join an otherwise compatible server using vanilla biomes and blocks.

Other mods may change that requirement. For example, a server using BOP's blocks and biomes also needs the appropriate client mods.

The server sends its biome colours through Minecraft's normal biome synchronisation, so clients without RTG can still see the server's water, grass, foliage, dry foliage, sky, fog and underwater fog colours.

Clients with RTG installed can customise their own colours. Explicit local colour preferences take priority over the server's preferences for those properties. RTG-specific grass variation also requires RTG on the client.

## Biomes and compatibility

RTG reshapes vanilla Overworld biomes and includes support for **Biomes O' Plenty on both Fabric and NeoForge**. BOP is optional. Install it separately with its own dependencies, using versions intended for your Minecraft version and loader.

Modern RTG's BOP integration doesn't require BiomeTweaker or Geographicraft. Those requirements apply to certain legacy RTG releases.

RTG supports Promenade and Terrestria through its Biolith adapter. Install matching versions and their required dependencies.

RTG also has a TerraBlender integration that can use compatible mods' biome placement preferences as a starting point. This doesn't guarantee complete support for every biome mod. Biome placement, surfaces, decorations and structures may need additional integration or tuning.

**Wilder Wild** surface biomes use RTG's own placement on Fabric and NeoForge. Install Wilder Wild and FrozenLib; Biolith and TerraBlender are optional for this integration. RTG respects Wilder Wild's biome-generation switches while retaining its surfaces, decorations and configured changes to vanilla biomes. Restart after changing generation switches.

Mods that replace the same terrain or biome-generation systems may conflict. When investigating a compatibility problem, compare against RTG and its required dependencies alone where possible.

## Configuration

With RTG installed on your client, open its settings using:

```text
/rtg config
```

On Fabric, the settings are also accessible through Mod Menu if it's installed. The command opens a client screen. Current World offers server-controlled generation settings when supported; only operators can save remote changes. The command isn't available on a client without RTG.

The settings screen covers:

- **World Layout Defaults**: initial values for new worlds, including biome region size, continental size, land/ocean balance and river spacing.
- **New World Defaults**: presets and individual generation restrictions for future worlds; also the instance-wide biome exclusions and fallback biome.
- **Current World**: saved generation restrictions for the connected RTG world, applied after reopening or restarting.
- **Biome Colours**: global defaults, mod defaults and individual biome overrides, with colour swatches and an in-world preview.
- **Client**: client-side rendering and diagnostic preferences.

Review and save changes when you're ready. Follow the screen's restart notices. Generation settings affect future generation rather than rebuilding existing terrain. World-creation defaults apply to new worlds, while local colour changes can be applied without regenerating chunks.

### Configuration files

RTG stores its settings under `config/rtg`:

| File | Purpose |
| --- | --- |
| `worldgen.json5` | World-creation defaults, generation policies and biome exclusions. |
| `biome-colours.json5` | Local colour preferences on a client, or server colour preferences on a dedicated server. |
| `client.json5` | Client rendering and diagnostic preferences. |
| `performance.json5` | [Terrain preparation](docs/CONFIGURATION.md#terrain-preparation) for all RTG worlds on this installation. |

The files include explanations of their settings. Stop the game or server before editing startup settings directly, and keep a backup of configurations you want to preserve. Dedicated-server colour changes require a restart and are sent when players connect.

In multiplayer, the server controls world generation. Editing your client's configuration doesn't edit the server's files.

## Performance

RTG uses Aggressive terrain preparation by default. No special JVM arguments are needed.
If another mod's biome changes seem to be missing, try the [compatibility settings](docs/CONFIGURATION.md#terrain-preparation)
and include the mode you tested in your report.

Generating new chunks takes more work than travelling through existing terrain. If exploration causes stalls, try reducing render distance or the server's view distance. Pre-generating an area can reduce generation work during later play.

Performance depends on your hardware, settings, other mods and how quickly new chunks are requested. When reporting a problem, a repeatable route and profiler recording are more useful than an FPS figure alone.

## Getting help and reporting problems

Use the repository's issue tracker for reproducible bugs. Include:

- Minecraft and RTG versions, plus the loader and its version.
- PinkLib, Fabric API where applicable, and the rest of your mod list.
- Steps to reproduce the problem and relevant configuration changes.
- The seed, dimension and coordinates for world-generation problems.
- Screenshots, including whether the affected chunks were generated before or after an update or settings change.
- The crash report and game log for crashes.

For performance problems, include render and simulation distances, whether you were exploring new terrain, and any profiler recording you have. Remove personal information before sharing logs.

Please identify the exact RTG project you're using. Original legacy RTG, RTG Plus, RTG Unofficial and RTG Community have separate releases and may behave differently.

## Contributing and integrations

For contributors, addon authors and modpack authors working with RTG's definitions:

- [Architecture](docs/ARCHITECTURE.md)
- [Configuration ownership and persistence](docs/CONFIGURATION.md)
- [Definition layering](docs/DEFINITION_LAYERING.md)
- [Decoration API](docs/DECORATION_API.md) and [examples](examples/)
- [Testing](docs/TESTING.md)
- [Performance troubleshooting](docs/PERFORMANCE_TROUBLESHOOTING.md)

The source uses shared code with separate Fabric, NeoForge and Forge modules. Workbench is a separate development tool and isn't required to play RTG or included in its runtime JARs.

## Building from source

Use Java 25 and the included Gradle wrapper. Run `gradlew.bat buildRuntime` on Windows
or `./gradlew buildRuntime` on Linux/macOS. This builds with Workbench disabled, even
when the local `.workbench` marker exists. Each loader's artifacts are written under
`fabric/build/libs`, `neoforge/build/libs` or `forge/build/libs`. Deeper Oceans
builds separately under `examples/deeper-oceans/<loader>/build/libs`.

Build source archives with `:fabric:sourcesJar :neoforge:sourcesJar :forge:sourcesJar`.
PinkLib resolves from GitHub Releases using `pinklibRepositoryUrl` and `pinklibReleaseTag`. For local Forge development, supply
`-PpinklibForgeJar=/absolute/path/to/PinkLib-26.2-0.3.2-forge.jar` to use an explicit
artifact. No sibling source checkout is required. See [testing](docs/TESTING.md)
for validation commands.

### Optional Workbench development tools

To author biomes, create an empty `.workbench` file in the project root and refresh Gradle.
IntelliJ then offers three **RTG + Workbench** profiles alongside the three plain **RTG** profiles.
The marker, generated launch configurations and personal game directories are ignored by Git.
See [Workbench development](docs/WORKBENCH.md) for setup, disposable worlds, Apply and Apply & Reload.
Workbench source is included for contributors; its classes remain outside the normal RTG JARs.

## Licence

RTG is licensed under GNU GPL version 3; see [LICENSE.txt](LICENSE.txt).
Separately licensed components retain their accompanying notices.

## Credits and component licences

Modern RTG builds on the work of the original RTG contributors. The historical project began as a fork of ted80's Realistic World Gen. Thanks to Zeno410, Team RTG and the wider community for their work on RTG over the years.

Modern noise generation uses KdotJPG's OpenSimplex2S. See [third-party notices](THIRD_PARTY_NOTICES.md) and the accompanying licence files for external components.

## Legacy RTG

These original releases use **Forge**. Modern RTG's installation instructions and dependencies don't apply to them.

| Minecraft | Original RTG version | Status | Downloads |
| --- | --- | --- | --- |
| 1.7.10 | 1.1.1.7 | Release | [Official files](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation/files/all) |
| 1.8.9 | 2.1.0.0 | Release | [Download](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation/files/2380010) |
| 1.10.2 | 4.1.3.0-FINAL | Release | [Download](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation/files/2550453) |
| 1.12.2 | 6.1.0.0-snapshot.1 | Beta snapshot | [Download and warnings](https://www.curseforge.com/minecraft/mc-mods/realistic-terrain-generation/files/2782568) |

### Minecraft 1.7.10

BOP, Highlands and ATG need **Climate Control or BiomeTweaker** to generate their biomes in an RTG world. The original installation notes also recommend **FastCraft** for performance. FastCraft is optional.

### Minecraft 1.8.9

BOP needs **Climate Control or BiomeTweaker**. The published 2.1.0.0 build is a release, despite the older forum post describing the 1.8.9 version as beta.

### Minecraft 1.10.2

BOP needs **Climate Control or BiomeTweaker**. Use **4.1.3.0-FINAL** for the final planned release. The 4.2.0.0 development snapshots on GitHub have separate world-compatibility warnings and aren't interchangeable upgrades.

### Minecraft 1.12.2

The original **6.1.0.0-snapshot.1** build is intended for testing with new worlds. Its release notes warn that worlds from other RTG versions, including earlier betas, aren't compatible, and that future compatibility shouldn't be assumed. Back up existing settings before following its configuration-reset instructions.

BOP needs **BiomeTweaker or Geographicraft** with this original snapshot. Requirements for RTG Plus and other forks may differ.

### Legacy documentation and history

The [original Minecraft Forum thread](https://www.minecraftforum.net/forums/mapping-and-modding-java-edition/minecraft-mods/2524489-realistic-terrain-generation-rtg-realistic-biomes) contains version-specific installation notes. For these legacy releases, dedicated servers use `level-type=RTG`, rather than modern RTG's `level-type=rtg:rtg`.

The [historical RTG wiki](https://github.com/Team-RTG/Realistic-Terrain-Generation/wiki) includes configuration and biome-support information. Some pages describe older builds, so check their version context against your release notes.

For the separate 1.12.x continuation, see [RTG Plus](https://github.com/Zeno410/Realistic-Terrain-Generation-Plus). Its support and release information are separate from modern RTG.

The [historical contributors](https://github.com/Team-RTG/Realistic-Terrain-Generation/graphs/contributors) preserve more of the project's history. Historical releases retain their own licence notices and documentation.
