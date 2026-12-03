# Workbench Forge checks

Run from the repository root after building PinkLib's Forge module:

```powershell
.\gradlew.bat :forge:runServer -PforgeWorkbenchServer
```

Each invocation creates a fresh instance under `forge/build/run/workbench-server/<identifier>`, accepts the EULA for that fixture and binds only to localhost on an automatically assigned port. It loads separate Workbench and fixture JARs. It doesn't use authoring profiles or saved settings.

The checks cover startup ordering, command registration, ticket identity and access guards, real pregeneration, pause/checkpoint restoration, LAN pausing, resume/cancel, cancelled restoration, stop-time ticket release and map-coverage cleanup. Reports are written to `build/reports/tests/workbench-forge-server/index.html` and `results.xml`. A per-invocation completion marker is written after successful shutdown. Missing completion fails the run.

Run this mode separately from other Forge fixtures. Logs and disposable worlds remain until `:forge:clean`. The server fixture covers server-adapter behavior. Client and integrated-world coverage use the separate commands below.

## Client and integrated worlds

```powershell
.\gradlew.bat :forge:runClient -PforgeWorkbenchClient
.\gradlew.bat :forge:runClient -PforgeWorkbenchClient -PforgeWorkbenchInWorld
```

The first run checks F7/F8 registration, commands, diagnostics-off feedback, option recovery and synchronous event forwarding. The second opens real editor sections, biome maps and terrain previews, saves and teleports to a waypoint, cancels and saves colour previews, applies changes and reopens the world, then creates and reopens a nursery.

Each invocation uses a new directory under `forge/build/run/workbench-client` or `workbench-inworld`. Reports are under `build/reports/tests/forge-workbench-client` or `forge-workbench-inworld`. Fixtures accept only the experimental-world confirmation during creation. Reports require the real shutdown event, and Gradle also requires a successful process exit and matching completion marker.

Add `-PforgeBopChecks` to the in-world command to use the pinned Forge BOP dependencies. This uses its own `bop-workbench-inworld` fixture and report directories. The `bopTestJarsDir` override described in the RTG Forge checks also applies.
