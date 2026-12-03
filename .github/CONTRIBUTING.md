# Contributing to RTG

Bug reports, focused fixes and improvements are welcome. For substantial terrain or
architecture changes, open an issue to discuss the intended result before starting.

## Branches and scope

Use `main` for current development. Version branches preserve older Minecraft lines;
confirm the target branch before proposing a backport. Keep unrelated changes separate.
Historical contributors and their work remain part of this repository's history.

## Development and validation

Use Java 25 and the included Gradle wrapper. Start with the [README](../README.md)
and [testing guide](../docs/TESTING.md). PinkLib is a separate dependency.
Run the checks relevant to your change and report what passed, failed or was not run.
For terrain changes, include the seed, coordinates, settings and comparison screenshots.
Automated tests do not replace in-game visual and performance review.

For biome authoring, follow the [Workbench guide](../docs/WORKBENCH.md). Workbench is optional;
create a local `.workbench` marker and refresh Gradle to enable its launch profiles. Apply writes
source defaults directly. Review the Git diff before committing and include only intended biome
changes, their generated resources and verification checksums. Refresh the definition reference
when needed. Apply & Reload regenerates the disposable testing world's Overworld.

## Code and data

Follow `.editorconfig` and the surrounding code. Use explicit imports, readable names,
short factual comments and straightforward control flow. Keep changes focused and
preserve existing copyright and licence notices.

Treat saved identifiers, world settings, random consumption and generation behaviour
as compatibility-sensitive. Explain intentional changes and their effect on existing
worlds. Review generated definition-reference changes before including them.

Do not include local worlds, caches, credentials, downloaded dependencies or IDE state.
RTG is distributed under GPLv3; see [LICENSE.txt](../LICENSE.txt).
