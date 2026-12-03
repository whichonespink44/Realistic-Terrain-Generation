package com.whichonespink.rtg.decoration.feature.boulder;

import java.util.List;

import com.whichonespink.rtg.decoration.brush.settings.WeightedBlock;

/**
 * Defines dimensions and a weighted material palette for slab boulders.
 *
 * <p>Heights are integer half-block units, from one through 14. Width bounds apply independently to the
 * sampled width and depth, from one through seven blocks. Construction validates ordered ranges and
 * copies the palette.
 *
 * <p>Editing methods return new settings and keep paired bounds ordered. SlabBoulders checks palette
 * entries against registered slab blocks when placing, rather than resolving materials here.
 */
public record SlabBoulderSettings(int minHeight, int maxHeight, int minWidth, int maxWidth,
                                  List<WeightedBlock> palette) {

    public SlabBoulderSettings {

        if (minHeight < 1 || maxHeight < minHeight || maxHeight > 14 || minWidth < 1 || maxWidth < minWidth || maxWidth > 7) {
            throw new IllegalArgumentException("Invalid slab boulder bounds");
        }

        palette = palette == null ? List.of() : List.copyOf(palette);
        if (palette.size() > 64) {
            throw new IllegalArgumentException("Too many slabs");
        }
    }

    public static SlabBoulderSettings defaults() {

        return new SlabBoulderSettings(2, 3, 2, 4, List.of(new WeightedBlock("minecraft:cobblestone_slab", 75), new WeightedBlock("minecraft:mossy_cobblestone_slab", 25)));
    }

    public SlabBoulderSettings palette(List<WeightedBlock> v) {

        return new SlabBoulderSettings(minHeight, maxHeight, minWidth, maxWidth, v);
    }

    public SlabBoulderSettings minHeight(int value) {

        return new SlabBoulderSettings(value, Math.max(value, maxHeight), minWidth, maxWidth, palette);
    }

    public SlabBoulderSettings maxHeight(int value) {

        return new SlabBoulderSettings(Math.min(minHeight, value), value, minWidth, maxWidth, palette);
    }

    public SlabBoulderSettings minWidth(int value) {

        return new SlabBoulderSettings(minHeight, maxHeight, value, Math.max(value, maxWidth), palette);
    }

    public SlabBoulderSettings maxWidth(int value) {

        return new SlabBoulderSettings(minHeight, maxHeight, Math.min(minWidth, value), value, palette);
    }

}
