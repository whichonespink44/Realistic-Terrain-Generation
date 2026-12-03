# Rock surface controls

Rock treatments are configured in `rtg:surface` / `rtg:settings`:

- `/mountain` contains the global treatment.
- `/rocks/<biome-id>` contains an explicit per-biome treatment. It takes precedence
  over the global treatment; global edits do not rewrite an existing override.

## Named controls

The `values` member is a JSON object of named numeric controls. Patch that object
or replace an existing named member to change one control without replacing the
others. This complete transaction changes two global controls:

```json
{
  "version": 1,
  "transactions": [{
    "id": "example:rock_controls",
    "edits": [{
      "action": "patch",
      "type": "rtg:surface",
      "definition": "rtg:settings",
      "path": "/mountain/values",
      "value": { "minimum_slope": 40, "paint_depth": 4 }
    }]
  }]
}
```

For an existing biome override, use a path such as
`/rocks/minecraft:stony_peaks/values/minimum_slope` with `replace` and a numeric
value. If the override does not exist, add it first or patch the `rocks` object.
See the [installable example layout](../examples/packs/rock-controls).

Names are case-sensitive. Values must be finite JSON numbers, not numeric strings.
Unknown names and out-of-range values reject the entire transaction. Independent
named edits accumulate in layer order; the later edit wins when both target the
same control. Removing a named control restores that control's built-in fallback
on resolution, not a value from an earlier layer. Prefer patching to replacing the
whole `values` object: omitted controls in a replacement use built-in fallbacks.

## Controls and bounds

The fallback column describes the Java treatment defaults, not necessarily the
shipped global or per-biome settings. Consult the [generated surface document](reference/definitions/surface/settings.json)
for those authored values. Scales and mix amounts are algorithm controls, not
promises of exact patch sizes or coverage percentages.

| Control | Minimum | Maximum | Fallback |
| --- | ---: | ---: | ---: |
| `shadow_cutoff` | -1 | 1 | -.35 |
| `shadow_mix_amount` | 0 | 1 | .30 |
| `gentle_slope_mix_amount` | 0 | 1 | .12 |
| `remaining_mix_1_amount` | 0 | 1 | .12 |
| `shadow_mix_patch_scale` | 3 | 7 | 5 |
| `gentle_slope_patch_scale` | 3 | 7 | 4 |
| `remaining_mix_1_patch_scale` | 3 | 7 | 4 |
| `minimum_altitude` | -64 | 320 | 80 |
| `paint_depth` | 1 | 6 | 6 |
| `remaining_mix_2_amount` | 0 | 1 | .42 |
| `remaining_mix_2_patch_scale` | 3 | 7 | 5 |
| `minimum_slope` | 0 | 85 | 45 |
| `transition_softness` | 0 | 1 | 0 |
| `pattern_scale` | .25 | 4 | 1 |
| `treatment_mode` | 0 | 6 | 0 |
| `layer_spacing` | 8 | 64 | 22 |
| `layer_undulation` | 0 | 64 | 5 |
| `seam_weathering` | 0 | 1 | .35 |
| `green_hollow_amount` | 0 | 1 | .3 |
| `pale_seam_width` | 0 | .15 | .035 |
| `broken_rock_preferred_slope` | 0 | 89 | 22 |
| `broken_rock_slope_spread` | 1 | 45 | 20 |
| `middle_slope_preferred_slope` | 0 | 89 | 48 |
| `middle_slope_spread` | 1 | 45 | 22 |
| `steep_face_preferred_slope` | 0 | 89 | 73 |
| `steep_face_spread` | 1 | 45 | 16 |
| `slope_transition_variation` | 0 | 15 | 4 |
| `rock_patch_scale` | .25 | 4 | 1 |
| `background_mix_amount` | 0 | 1 | .4 |
| `background_patch_amount` | 0 | 1 | 0 |
| `background_patch_scale` | .25 | 4 | 1.5 |
| `cover_bias` | -1 | 2 | .65 |
| `cover_maximum_slope` | 15 | 80 | 55 |
| `cover_shelter_influence` | 0 | 3 | 1 |
| `cover_patch_scale` | 1 | 12 | 4 |

Altitude, paint depth and layer spacing/undulation relate to block coordinates.
Slope controls and slope variation use degrees. The four original mix patch-scale
controls are noise-octave exponents, not block distances. Use whole numbers for
those controls, altitude, paint depth and treatment mode; existing saved numeric
values retain the runtime's original rounding behaviour.

## Treatment modes and materials

| `treatment_mode` | Treatment |
| ---: | --- |
| 0 | Original shading |
| 1 | Layered rock |
| 2 | Slope blend |
| 3 | Snowfields + rock |
| 4 | Hillside turf + rock |
| 5 | Scree + grassy passes |
| 6 | Sheltered woodland floor |

Not every control applies to every mode. Original shading uses its cutoff and
mix controls. Layered rock adds layer/seam controls. Slope blend uses preferred
slopes, their spreads and coherent rock patches. Cover modes additionally use
`cover_bias`, `cover_maximum_slope`, `cover_shelter_influence` and
`cover_patch_scale`. `green_hollow_amount` is separate from those cover controls.
Regional palettes and climate-led `snowCover` have their own eligibility rules,
described in [definition layering](DEFINITION_LAYERING.md#regional-rock-palettes).

`materials` remains an ordered ten-block list. Material roles vary by treatment;
regional dark palettes replace the eight rock slots, retaining the final two cover
slots. `ground` selects eligible existing materials. `enabled` controls whether
that treatment is applied. The legacy `shadowOnly` field is retained for saved
compatibility but is not consulted by the current painters.

## Compatibility and lifecycle

Workbench and stored generation snapshots retain their numeric arrays. The
adapter converts them into named definition controls, then reconstructs the same
runtime settings after resolution. This does not change noise sampling, painting
or the authored values.

Older definition edits may still supply whole numeric `values` arrays. Recognised
legacy lengths are expanded exactly as stored settings were, then converted to
named controls before the next edit, including within the same transaction. A
later pack can therefore edit a named field after an older pack replaces the
array. Numeric array-index paths remain unsupported.

Definitions are resolved at world startup. Test generation changes in a fresh
world or regenerated chunks; an edited pack does not repaint existing blocks.
The generated reference describes bundled defaults and can omit optional fields
such as `regional` and `snowCover`. It is not an exhaustive schema or an export of
local Workbench drafts.
