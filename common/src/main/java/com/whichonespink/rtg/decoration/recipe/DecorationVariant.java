package com.whichonespink.rtg.decoration.recipe;

import java.util.HashSet;
import java.util.List;

import com.whichonespink.rtg.decoration.brush.Brush;

/**
 * Decoration content keyed by a regional variant ID.
 */
public record DecorationVariant(String id, boolean inherit, List<Brush> brushes) {

    public DecorationVariant(String id, List<Brush> brushes) {

        this(id, false, brushes);
    }

    public DecorationVariant {

        if (id == null || !id.matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) {
            throw new IllegalArgumentException("Expected a namespaced regional variant ID");
        }

        brushes = List.copyOf(brushes);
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

        return new DecorationVariant(id, inherit, replacement);
    }
}
