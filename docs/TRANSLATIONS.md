# Translating RTG and Deeper Oceans

RTG uses Minecraft language resources. The same resources ship with Fabric, NeoForge and Forge.

- RTG: `common/src/main/resources/assets/rtg/lang/en_us.json`
- Deeper Oceans: `examples/deeper-oceans/common/src/main/resources/assets/rtg_deeper_oceans/lang/en_us.json`

Copy the English file beside itself using Minecraft's locale filename, such as `de_de.json` or
`pt_br.json`. Translate values only. Keep keys, biome identifiers, filenames and hexadecimal colour
examples unchanged. Missing entries fall back to English; partial translations are welcome.

Preserve substitution arguments. `%s` inserts a value; `%1$s` and `%2$s` allow a sentence to reorder
its arguments. Use `%%` for a literal percent sign. Deeper Oceans supplies separate one-block and
multiple-block messages in each direction. Translate each complete message rather than its fragments.

Run `./gradlew test-translations` (or `gradlew.bat test-translations` on Windows). The root `check`
and `build` also run this validation. It rejects duplicate keys, non-string values, unknown keys and
incompatible placeholders, and reports missing translations. It does not judge translation quality.

In Minecraft, select the language and check the RTG settings, world-creation controls, colour editor,
review/save screens and Deeper Oceans sliders. Check long labels, tooltips and smaller GUI sizes.
Technical exception details, configuration identifiers and log output can remain in English.
Workbench translation is outside this pass.

Addon authors can override `CreationSettingsExtension.titleComponent()` with a translatable
component. Its default implementation preserves the existing `title()` contract for older addons.
