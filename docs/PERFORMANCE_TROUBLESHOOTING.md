# Performance troubleshooting

This guide is for contributors investigating RTG's generation performance and mod authors isolating
compatibility problems. RTG's production optimisations are enabled by default. The switches below are
comparison tools, not a recommended set of launch arguments or a general performance preset.

They don't change saved authoring settings and aren't intended to change generated terrain, biome
placement, surfaces or decorations. Report any observed generation difference as well as timing results.
RTG doesn't automatically start a profiling recording just because it's installed.

For a suspected biome mod conflict, start with the [terrain preparation modes](CONFIGURATION.md#terrain-preparation).
Record the active mode before trying any diagnostic JVM switches.

## Reproducing a performance problem

Start with a concrete symptom: slow generation, delayed chunks, low frame rate, server tick delays or
long pauses. Record when it happens and what the player is doing. These symptoms can have different causes.

For a useful baseline and comparison:

1. Record the RTG, Minecraft, loader and Java versions, installed mods, heap settings and JVM arguments.
2. Keep the seed, generation settings, data packs, render distance and simulation distance unchanged.
3. Use the same route, movement mode and approximate speed. Record the route's coordinates and duration.
4. Distinguish newly generated chunks from chunks already saved to disk. To compare generation, start
   each run from a separate copy of the same pre-run world, with the test route still ungenerated.
5. Keep the warm-up and recording windows comparable. Repeat runs before attributing a small difference
   to a code change or switch. Note background activity and other changes that might affect the result.

Loading existing chunks measures a different workload from generating them. Restarting Minecraft clears
process-local caches, but doesn't remove saved chunks or guarantee identical operating-system caches.
Don't use a second trip through an already-generated route as the generation comparison for the first trip.

## Collecting and interpreting evidence

Collect evidence from the process doing the work. In single-player, the client process also hosts the
integrated server. With a dedicated server, client and server recordings describe different parts of the
experience. A client-only capture can't explain all server-side generation delays.

| Evidence | What it helps establish | What it doesn't establish alone |
| --- | --- | --- |
| CPU samples | Which methods and threads were executing during the recording. | Exact call counts or all time spent blocked or waiting. |
| Allocation samples | Where sampled objects were created and which paths allocate heavily. | Which objects remain alive, or whether there's a memory leak. |
| GC events and heap occupancy | Collection frequency, pause durations and changes in heap use. | The ownership paths keeping particular objects alive. |
| Heap snapshots | Retained objects and references that keep them reachable at capture time. | Allocation history or proof that retained objects will never be released. |
| Frame, tick and chunk timing | When visible or server-side delays happened. | The cause without matching execution, GC or other evidence. |

Java Flight Recorder (JFR) can capture several of these event types, depending on the recording settings.
State which events were enabled. An absent event isn't evidence that the corresponding activity didn't
happen if it wasn't being recorded. Sampling gives estimates, not an exact trace of every operation.

Match reported pauses to timestamps in the evidence. A visible freeze isn't automatically a GC pause,
and high allocation isn't automatically a leak. For suspected retention, compare captures at equivalent
lifecycle points and inspect ownership paths. A larger heap can postpone pressure without explaining it.

Use the same profiling settings on both sides of a comparison. Profiling has overhead, and heap dumps or
heap-census operations can disturb the run. Record when intrusive captures occurred so their pauses aren't
mistaken for ordinary gameplay behaviour. Review recordings and logs for personal information before sharing.

## Controlled optimisation comparisons

Change one relevant switch at a time from the default baseline, then repeat the workload. Removing the
argument restores the default. Disabling several unrelated optimisations at once makes attribution harder.

Add switches to Java/JVM arguments, not Minecraft game arguments or RTG's JSON5 configuration. For example:

```text
-Drtg.disableNativeNoiseReuse=true
```

The value `true` disables the named optimisation. Fully restart the relevant process after changing it.
For dedicated servers, use the launch script's JVM options or argument file. JVM properties must reach Java
before the server entrypoint, not be appended as Minecraft arguments. Client arguments don't change a
remote server's behaviour.

Some switches omit mixins at startup. Others leave the mixins installed and bypass their optimised
behaviour, so they might not resolve a mixin-application conflict. The reference explicitly identifies
switches that omit mixins.

Parent switches can make narrower comparisons ineffective. For example, disabling surface-rule
optimisation disables its routing, biome lookup and random-gradient optimisations together. Disabling
chunk density caching also disables the direct spline, constant-chain and scratch-addition adapters gated
by it. Test a subordinate feature with its parent enabled unless the interaction itself is under investigation.

The switch descriptions also appear as an informational help comment in `config/rtg/worldgen.json5`.
Editing that comment doesn't change any optimisation. Generation-changing controls aren't included here.

## Switch reference

### Surface evaluation

| JVM argument | Effect |
| --- | --- |
| `-Drtg.disableSurfaceRuleOptimization=true` | Disables all optimized surface evaluators, routing, biome lookup and random-gradient reuse. Omits the surface optimization mixins. |
| `-Drtg.disableSurfaceRouting=true` | Disables pruning of impossible biome surface branches. Omits routing preparation mixins. Other surface optimizations remain active. |
| `-Drtg.disableSurfaceBiomeLookup=true` | Disables surface-scoped biome lookup reuse. Omits its lookup mixin. Other surface optimizations remain active. |
| `-Drtg.disableSurfaceRandomReuse=true` | Disables direct positional random-gradient evaluation. Omits gradient optimization mixins. |
| `-Drtg.disableSharedSurfaceBiomes=true` | Disables cross-worker surface-biome sharing. The bounded worker-local cache remains active. |

### Terrain queries and aquifers

| JVM argument | Effect |
| --- | --- |
| `-Drtg.disableNativeNoiseReuse=true` | Disables exact native noise reuse in terrain queries and omits its noise-call interception. |
| `-Drtg.disableTerrainQueryReuse=true` | Disables repeated nominal terrain-height query reuse. Native noise reuse is controlled separately. |
| `-Drtg.disableRiverColumnCache=true` | Disables exact river-column reuse in RTG aquifer handling. The aquifer mixin remains installed. |

### Density preparation and evaluation

| JVM argument | Effect |
| --- | --- |
| `-Drtg.disableDensityGraphMapping=true` | Disables optimized density graph preparation, wrapper caching and mapped runtime adapters as a group. The mixin remains installed. |
| `-Drtg.disableDensityWrapperCache=true` | Keeps the native wrapper lookup map. Other density mapping optimizations remain active. |
| `-Drtg.disableTemporaryDensityWrappers=true` | Keeps pure native expression lookups for the lifetime of each RTG noise chunk. Hash-table release remains separate. Use for memory and generation-speed comparisons. |
| `-Drtg.disableDensityHashRelease=true` | Keeps preparation hash tables for the lifetime of each RTG noise chunk. Diagnostic fallback. Increases retained memory without changing terrain. |
| `-Drtg.disableDensityPreparationReuse=true` | Disables sharing prepared density mapping results between operations within a sampler. The mapping mixin remains installed. |
| `-Drtg.disableDensityTableReuse=true` | Disables reuse of cleared density-mapping preparation tables. Mapping results are still computed normally. |
| `-Drtg.disableDensityHashTableReuse=true` | Disables reuse of cleared expression-hash tables between preparations. Hash-table release remains separate. |
| `-Drtg.disableTemporaryWrapperTableReuse=true` | Disables reuse of cleared temporary wrapper tables between preparations. Temporary lookup release remains separate. |
| `-Drtg.disableChunkDensityCache=true` | Disables chunk-local horizontal density caches and the runtime adapters gated by them (direct splines, constant chains and scratch addition). |
| `-Drtg.disableDirectSplines=true` | Disables direct runtime spline adapters. Spline preparation reuse remains active. |
| `-Drtg.disableConstantChains=true` | Preserves native evaluation order for constant additions and multiplications while retaining other density adapters. |
| `-Drtg.disableDensityScratchReuse=true` | Disables temporary-array reuse for native density batch additions. |

RTG applies density graph mapping to routers that reference `rtg:terrain/complete/region` or
`rtg:baseline_v1/terrain/complete/region` in the erosion slot. This includes packs that keep that
reference and customise other parts of the router. Other routers use Minecraft's own traversal.

RTG folds consecutive constant additions and multiplications into a single scale and offset.
Floating-point rounding can change whether a density just above or below zero produces solid
terrain. To investigate a custom density rule, restart with `-Drtg.disableConstantChains=true`
and compare freshly generated chunks at the same coordinates and seed.

### Structures and ores

| JVM argument | Effect |
| --- | --- |
| `-Drtg.disableStructureHeightCache=true` | Disables exact structure height caching and its scoped sampler reuse. Structure mixins remain installed. |
| `-Drtg.disableStructureNoiseReuse=true` | Disables prepared structure sampler reuse while retaining exact height caching. Structure mixins remain installed. |
| `-Drtg.disableOreWorkReuse=true` | Disables ore helper/cursor reuse and prepared height-range shortcuts. Omits ore optimization mixins. Authored ore restrictions remain active. |

## What to include in a performance report

Include enough information for another contributor to repeat the workload and interpret the captures:

- The symptom, when it starts and whether it affects frames, server ticks, chunk generation or several of these.
- RTG, Minecraft, loader and Java versions, mod list, relevant packs and generation settings.
- CPU, available memory, maximum Java heap, render/simulation distances and all non-default JVM arguments.
- Single-player or dedicated-server setup, and which process each recording came from.
- Seed, route coordinates, movement mode, duration and whether the route was already generated.
- Baseline and comparison captures with identical profiling settings, plus the exact change between runs.
- Relevant log messages and timestamps for noticeable pauses or intrusive diagnostic captures.
- Any terrain, biome or decoration differences observed during the comparison.

Separate observations from explanations. For example, report a measured GC pause and its time in the run,
then identify the evidence supporting any suspected allocation or retention cause. Keep raw captures
available alongside summaries so another contributor can check the interpretation.
