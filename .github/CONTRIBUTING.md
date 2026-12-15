# Contributing to RTG

Bug reports, focused fixes and improvements are welcome. You are welcome to submit a PR
directly. For substantial changes or new features, we recommend discussing your idea in
[the RTG Discord](https://discord.gg/rVAhxRxtB2) first. This is a recommendation, not a
prerequisite. Not every useful feature will fit RTG; discussing an idea early can help
avoid spending time on an approach we are unlikely to merge.

## Project scope

RTG focuses on realistic terrain and breathtaking landscapes within Minecraft's
world-generation system. Its scope includes Overworld terrain shaping, biome placement,
surfaces, decorations and underground terrain, together with configuration and authoring
tools that support those features.

RTG is Overworld-only. Nether, End and other dimensions are outside its scope, and their
generation should remain unaffected. RTG primarily works with existing blocks and biomes;
unrelated gameplay systems and content are outside its focus.

Broad mod compatibility, performance and maintainability are core priorities. Preserve
player choice: RTG has a separate world type, selected initially for fresh world creation,
and ordinary vanilla Default worlds remain available with RTG installed. Compatibility
fixes should preserve agreed behaviour; broader design changes need separate discussion.

## Branches and scope

Use `main` for current development. Version branches preserve older Minecraft lines;
confirm the target branch before proposing a backport.

Target one specific problem or feature per PR. Include supporting changes needed for that
purpose, but submit unrelated fixes, optimisations and features as separate PRs. Multiple
focused PRs are welcome and make review, testing and integration easier for everyone.
Historical contributors and their work remain part of this repository's history.

## Development and validation

Use Java 25 and the included Gradle wrapper. Start with the [README](../README.md)
and [testing guide](../docs/TESTING.md). PinkLib is a separate dependency.
Run the checks relevant to your change and report what passed, failed or was not run.
Describe how you tested the change, including relevant Minecraft, loader and mod versions,
known limitations and untested areas. Contributors are not expected to test every loader
for every change; be clear about the coverage you achieved. Maintainers independently
verify changes before merging, with checks proportionate to their impact.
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

## Review and integration

We consider whether a contribution fits RTG's direction, preserves compatibility where
practical, avoids unjustified performance regressions and is clear enough to maintain.
A useful feature may still be declined if its complexity or ongoing support burden
outweighs its benefit. Submission does not guarantee acceptance of every part of a PR.

Maintainers may adapt, narrow or partially incorporate contributions. We normally bring
contributions into a separate integration branch, retain the original commits and author
attribution, and make our adjustments in follow-up commits. We explain substantial
changes and link the resulting integration PR when closing the original contribution.
This lets us finish useful contributions without requiring another round of changes
from their authors.

Accepted contributions enter the normal `main` development workflow. Merging a PR does
not trigger or promise a release. A verified fix for a serious, widespread crash may
justify an expedited release.
