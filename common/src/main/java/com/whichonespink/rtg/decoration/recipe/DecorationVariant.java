package com.whichonespink.rtg.decoration.recipe;

import java.util.HashSet;
import java.util.List;

import com.whichonespink.rtg.decoration.brush.Brush;
import com.whichonespink.rtg.decoration.region.RegionVariant;

/**
 * An independently editable brush composition with a stable regional identity.
 */
public record DecorationVariant(String id, String name, double weight, List<Brush> brushes) {

    public DecorationVariant {

        new RegionVariant(id, weight);
        if (name == null || name.isBlank() || name.length() > 80) {
            throw new IllegalArgumentException("Variant name must contain 1 to 80 characters");
        }

        brushes = brushes == null ? List.of() : List.copyOf(brushes);
        if (brushes.size() > 64) {
            throw new IllegalArgumentException("Maximum 64 brushes per variant");
        }

        var ids = new HashSet<String>();
        for (Brush brush : brushes) {
            if (!ids.add(brush.id())) {
                throw new IllegalArgumentException("Duplicate brush ID in variant " + id);
            }
        }
    }

    public DecorationVariant brushes(List<Brush> replacement) {

        return new DecorationVariant(id, name, weight, replacement);
    }

    public DecorationVariant copy(String newId, String newName) {

        return new DecorationVariant(newId, newName, weight, brushes);
    }

    public RegionVariant region() {

        return new RegionVariant(id, weight);
    }
}
