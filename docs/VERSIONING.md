# RTG versioning and world compatibility

This policy starts with the first stable release of modern RTG, `8.0.0`. Alpha and Beta builds
can change generation between updates, even within the same numbered series. Back up a world
before upgrading and try the upgrade on a copy.

## Reading the filename

In `RTG-26.2-8.0.1-fabric.jar`, `26.2` is the Minecraft version, `8.0.1` is the RTG version,
and `fabric` is the loader. Install the build matching both your game and loader.

| Example RTG version | Meaning |
| --- | --- |
| `8.0.0-beta.1` | First Beta. The stable generation guarantee has yet to start. |
| `8.0.0` | First stable build and starting point for the 8.0 generation series. |
| `8.0.1` | Patch. Preserves generation within the 8.0 series under matching conditions. |
| `8.1.0` | Minor release. Newly generated chunks may differ from the 8.0 series. |
| `8.1.1` | Patch compatible with 8.1.0. It retains the 8.1 generation changes. |
| `9.0.0` | Major architectural or generation overhaul. Check the migration notes before updating. |

## Two questions to ask before updating

**Can I keep playing my save?** Save compatibility means the new setup can open and continue
the existing world. Check the release notes for supported upgrades and any migration steps.

**Will new chunks match the old ones?** Generation compatibility means the update preserves
how the same seed generates terrain, caves, rivers, biome placement, surfaces and decorations.
A compatible patch should introduce no new seams. Existing chunks keep their generated content.
A save-compatible update can still leave a visible boundary where exploration continues.

The comparison assumes matching world settings, generation policies, data packs, addons and
other generation inputs. Changing those inputs can change new chunks even on the same RTG build.
Existing variation from generation order or interactions with other mods can still occur.

## Moving between Minecraft versions

A Minecraft port can keep its RTG version if generation remains compatible. For example,
`RTG-26.2-8.0.1-fabric.jar` and `RTG-26.3-8.0.1-fabric.jar` would belong to the same generation
series **if that upgrade had been verified**. These filenames illustrate the rule. They do
not announce a port or certify that particular upgrade.

If a Minecraft change alters RTG's output, the new build moves to at least the next minor
series, such as `RTG-26.3-8.1.0-fabric.jar`. The same rule applies when RTG makes the change.
Adding a biome to Minecraft alone does not establish whether it will appear in an RTG world.

## Release checks

Before retaining a generation series, compare the proposed build with its stable baseline
using matched seeds, settings, coordinates and generation orders. Check stored biomes, actual
blocks through surfacing and carving, and final decoration placements. Repeat the baseline
to distinguish existing variation from new differences. Investigate differences even when
the change was intended as a bug fix or optimisation.

Separately, open a copy of an older save, generate across an explored edge, save and reopen.
Document the tested Minecraft and RTG upgrade pairs, save compatibility, generation compatibility
and any required changes to settings or packs. If compatibility remains unverified, withhold
the compatibility claim and resolve the uncertainty before shipping in the same stable series.
