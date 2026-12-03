package com.whichonespink.rtg.decoration.brush;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.PatchSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Provides patch-family defaults and material suggestions through BrushRegistry.
 *
 * <p>Type-based creation requires a registered patch type. Material lookup returns an empty list for
 * unknown types or other families. Feature classes supply their own suggested materials and defaults.
 *
 * <p>Explicit settings create an enabled brush with a fresh id, serialized PatchSettings and the supplied
 * attempt count and patch strength. This class doesn't generate the patch itself.
 */
public final class PatchBrushes {

    public static final Map<String, String> TYPES = BrushRegistry.types(BrushRegistry.Family.PATCH);

    public static List<String> materials(String type) {

        Objects.requireNonNull(type);
        BrushRegistry.Entry entry = BrushRegistry.entry(type);
        if (entry == null || entry.family() != BrushRegistry.Family.PATCH) {
            return List.of();
        }

        return entry.materials().get();
    }

    public static Brush create(String type) {

        return BrushRegistry.require(type, BrushRegistry.Family.PATCH).factory().get();
    }

    public static Brush create(String id, String name, PatchSettings settings, double attempts,
                               double patchStrength) {

        return new Brush(UUID.randomUUID().toString(), name, id, true,
            new BrushDistribution(attempts, 64, patchStrength),
            RecipeBook.GSON.toJsonTree(settings).getAsJsonObject());
    }
}
