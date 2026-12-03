# Testing

Run commands from the repository root with Java 25 and the Gradle wrapper.
Use `gradlew.bat` on Windows or `./gradlew` on Linux/macOS. Python-based isolated
launcher scripts also require Python 3.

## Standard checks

`gradlew.bat buildRuntime` builds RTG and Deeper Oceans for Fabric, NeoForge and Forge,
with Workbench disabled even when `.workbench` exists. In IntelliJ, run **buildRuntime**
under the root project's **Tasks > build** group. `build -Pworkbench=false` remains equivalent.
It runs registered verification, including the Fabric server GameTests, configuration
checks, approved-resource checks, definition-reference checks and archive checks.
NeoForge test compilation alone is not execution of its live test scenarios.

PinkLib remains a separate dependency. An explicit Forge runtime artifact may be
supplied using `-PpinklibForgeJar=/absolute/path/to/PinkLib-26.2-0.3.2-forge.jar`.

## Focused checks

| Command | Coverage |
| --- | --- |
| `test-config` | Configuration lifecycle and definitions. |
| `test-reporting` | Standalone reporting regression checks. |
| `test-definition-reference` | Repeatable exports and approved-value mapping. |
| `test-translations` | Language keys and placeholder consistency. |
| `test-deeper-oceans` | Addon settings, persistence and archive boundaries. |
| `:fabric:verifyApprovedDefaults` | Approved resource hashes and snapshot agreement. |
| `:fabric:verifyPinkLibDependency` | Fabric PinkLib runtime dependency identity. |
| `:neoforge:verifyRuntimeArtifact` | Runtime services and archive boundaries. |
| `:forge:verifyDistribution` | Forge binary/source packaging. |

`generateDefinitionReference` exports to `build/reference/definitions`.
`updateDefinitionReference` updates the tracked reference; review the diff before
committing. `verifyDefinitionReference` detects drift without updating tracked files.

## In-game scenarios

These tasks launch Minecraft and use disposable fixtures:

| Command | Scenario |
| --- | --- |
| `test-fabric-server` | Fabric server GameTests. |
| `test-fabric-client` | Fabric client scenario; optional `-PsmokeSnowFix=true/false`. |
| `test-neoforge-server` | Isolated dedicated-server checks. |
| `test-neoforge-client` | Paired multiplayer client/server checks. |
| `test-neoforge-singleplayer` | World creation, editing and reopening. |
| `test-neoforge-climate-sync` | Colour synchronisation on reconnect. |
| `test-neoforge-bop-server` | BOP dedicated-server integration. |
| `test-neoforge-bop-singleplayer` | BOP world creation and reopening. |
| `test-biolith` | Biolith replacements with supplied biome-mod JARs. |
| `test-deeper-oceans-fabric-server` | Optional addon lifecycle checks. |
| `test-deeper-oceans-neoforge-server` | Optional addon lifecycle checks. |

Supply Biolith test dependencies as semicolon-separated paths with
`-PbiolithTestJars`. BOP fixtures support `-PbopTestJarsDir` for local dependency
files. Follow launcher instructions for Minecraft EULA acceptance. Never point a
test fixture at a player world you want to keep.

## Reports and validation limits

The combined report is `build/reports/tests/index.html`. It distinguishes executed
checks, compilation-only results and scenarios that were not selected. Test outputs
and disposable worlds are created beneath `build` or `tmp`.

Source tests are under `tests/common`, `tests/fabric`, `tests/neoforge` and
`tests/forge`. They are excluded from runtime JARs. Public API examples compile
with the isolated test sources and are packaged separately.

Passing automated checks does not establish visual quality, live client behaviour,
performance under every workload or compatibility with every mod combination.
Terrain and decoration changes still need in-game review. Include the seed,
coordinates, loader, settings and whether the affected chunks were regenerated
when reporting generation problems.


## Optional Workbench checks

Use `gradlew.bat build test-workbench -Pworkbench=true` to include the Workbench modules without
creating a local marker. This compiles the development tools and runs their registered checks.
`test-workbench` covers editor/climate, lifecycle and diagnostics checks; the enabled build also runs
`:workbench:fabric:verifyDefaultsPromotion` for source saving, discard boundaries and recovery.
Use `-PruntimeOnly` for `test-fabric-client` so the client smoke scenario remains authoring-free.

Workbench live scenarios are separate: `test-workbench-neoforge-server`,
`test-workbench-neoforge-client`, `test-workbench-neoforge-inworld` and
`test-workbench-neoforge-bop-inworld`. Run with `-Pworkbench=true`; optional integration dependencies
must be available. Compilation does not establish live-client acceptance.

See [Workbench development](WORKBENCH.md) for the six launch profiles and source-default editing.
Review Git changes after Apply. Apply & Reload regenerates the disposable world's Overworld.
