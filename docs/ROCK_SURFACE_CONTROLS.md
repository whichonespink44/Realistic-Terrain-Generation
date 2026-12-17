# Terrestrial rock controls

The [rock controls pack](../examples/packs/rock-controls) edits the existing Stony Peaks
treatment. It reduces the shading depth from six blocks to four and replaces stone with
basalt in dark regions. Other regional replacements and the ordered mix list stay intact.

```json
{
  "version": 1,
  "transactions": [
    {
      "id": "rtg_example:stony_peaks_rock",
      "edits": [
        {
          "action": "patch",
          "type": "rtg:surface",
          "definition": "rtg:settings",
          "path": "/ground/features/minecraft:stony_peaks/treatment/rock",
          "value": {
            "depth": 4,
            "dark": {
              "minecraft:stone": "minecraft:basalt"
            }
          }
        }
      ]
    }
  ]
}
```

Use `patch` to change individual fields of an existing object. A biome without a
treatment needs one first. See the [surface defaults](reference/definitions/surface/settings.json)
and [definition layering guide](DEFINITION_LAYERING.md).

| Rock field | Effect |
| --- | --- |
| `enabled` | Enables rock shading for this treatment. |
| `base` | A block ID for Replace mode. An empty string keeps the underlying rock. |
| `depth` | Number of eligible layers from the surface, from 1 to 64. |
| `mixes` | Up to 32 ordered rock rules. The first eligible match with a usable material wins. |
| `dark` | Optional map from ordinary block IDs to replacements in dark regions. Unmapped materials keep their ordinary appearance. |

Extend mode applies rock mixes to eligible native stone. Replace mode also supports
a fixed rock base and competition with strata. Strata take precedence unless
`rockFirst` is enabled on the treatment. Snow cover has its own controls.

Regional selection uses a shared geographical signal and patch noise near the boundary.
Changing a replacement material leaves the region boundaries and the mix distribution intact.
