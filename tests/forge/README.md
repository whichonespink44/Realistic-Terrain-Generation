# Forge adapter checks

These opt-in checks launch Minecraft in `forge/build/run/server` and `forge/build/run/client`. They don't use the authoring profiles. Their sources and metadata are separate from the RTG runtime sources.

Build PinkLib's Forge module first, then run from RTG:

```powershell
.\gradlew.bat :forge:runServer -PforgeSmoke
.\gradlew.bat :forge:runClient -PforgeSmoke
.\gradlew.bat :forge:runClient -PforgeSmoke -PforgeColourChecks
```

Development launches use the matching PinkLib JAR from the sibling `Pink-Lib` checkout. Supply `-PpinklibForgeJar=<absolute path>` to use another local build. Nothing is downloaded from or published to an artifact host by this override.

The server fixture accepts the EULA for its isolated instance, binds to localhost on port 25597 and creates an RTG world with seed 1234. It checks service discovery, codec registration, bundled packs, native feature order, decoration seed indexes and cache refresh with attachments. It also checks effective climate, modifier ownership, weather samples, registry codecs and known-pack metadata. Shared colour checks exercise vanilla registry packets, local precedence and restoration. The client fixture opens the shared RTG settings screen after reaching the title screen. Each writes a completion marker and closes. A missing marker fails the Gradle task. Logs and worlds remain until `:forge:clean`.

The colour client mode creates a disposable world and accepts its experimental-world confirmation. It checks climate registry synchronization, receipt of the colour snapshot, local colour preview, return to the editor and native restoration after disconnect. This uses an integrated connection. Vanilla-client compatibility is covered by packet checks, not a live vanilla client in this fixture.

For BOP integration, add `-PforgeBopChecks` to either the server command or the colour client command. These runs use separate `forge/build/run/bop-server` and `bop-client` instances. They check contributed biome selection, sample chunk generation and TerraBlender surface dispatch, including preservation of RTG's vanilla surface rules and idempotent binding.

BOP tests resolve pinned Forge releases of Biomes O' Plenty, GlitchCore and TerraBlender from Maven. SHA-256 checks and loader metadata are validated before launch. To use already downloaded copies, supply `-PbopTestJarsDir=<directory>` containing exactly the three pinned Forge JARs listed in `gradle/forge-bop-test-dependencies.gradle`. The same validation applies to local copies. BOP isn't added to ordinary runs or required by RTG.

Workbench has separate checks under `tests/workbench/forge`. These automated checks don't replace in-game visual acceptance.

## Deeper Oceans

Build the Forge addon with `:examples:deeper-oceans:forge:build`. Its binary and source JARs contain only addon code, with no RTG runtime or test classes. The root build includes it. Forge RTG distribution packaging is still separate from these development checks.

Run the client editor, saved-depth and Re-create checks with:

```powershell
.\gradlew.bat :forge:runClient -PforgeSmoke -PforgeColourChecks -PforgeDepthClient
```

This installs the packaged addon only into `forge/build/run/depth-client`. The fixture tests Cancel and Done, applies 40-block ocean and 20-block shelf adjustments, and verifies saved layout and addon choices through Re-create.

To exercise the dedicated-server lifecycle, choose a new identifier for each full run and execute the stages in order:

```powershell
$fixture = [guid]::NewGuid().ToString('N')
foreach ($stage in @('old', 'installOld', 'create', 'reopen', 'remove', 'reinstall', 'pack', 'vanilla')) {
    .\gradlew.bat :forge:runServer "-PforgeDepthStage=$stage" "-PforgeDepthFixture=$fixture"
    if ($LASTEXITCODE -ne 0) { throw "Depth stage failed: $stage" }
}
```

Each stage uses the same isolated fixture under `forge/build/run/depth/<identifier>`. It checks existing-world opt-in, creation defaults, saved choices after defaults change, addon removal/reinstallation, data-pack precedence and vanilla-world isolation. Completion markers are written after server shutdown. These fixtures remain until `:forge:clean`.


## Packaged distributions

Add `-PforgePackagedChecks` to the smoke server or client commands to load RTG and PinkLib from their JARs. This removes loose RTG classes and JSON5 from the development classpath and uses manifest mixin discovery. The instances use a `packaged-` prefix under `forge/build/run`, separate from normal development fixtures. The colour and Deeper Oceans client flags can be combined with this mode.

`:forge:build` produces binary and source JARs and verifies the runtime artifact contents. Root `build` and `collectModJars` collect RTG, PinkLib and Deeper Oceans under `build/mods/forge`, alongside the Fabric and NeoForge folders. Workbench and test JARs aren't collected.

## Authoring profiles

The shared IntelliJ configurations `RTG Authoring (Forge)` and `RTG + BOP Authoring (Forge)` use `:forge:runClient -PforgeAuthoring`, with `-PforgeBopAuthoring` for BOP. They load Workbench and keep persistent settings and worlds under `run-forge` and `run-forge-bop`. They don't install Deeper Oceans automatically.

BOP authoring uses the same pinned, verified dependencies and local override as the BOP fixtures. Authoring flags can't be combined with test fixture flags. Running a profile doesn't reset its settings or worlds.
