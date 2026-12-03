package com.whichonespink.rtg.decoration.brush;

import java.util.Map;
import java.util.UUID;

import com.whichonespink.rtg.decoration.brush.settings.BrushDistribution;
import com.whichonespink.rtg.decoration.brush.settings.UnderwaterSettings;
import com.whichonespink.rtg.decoration.recipe.RecipeBook;

/**
 * Creates underwater-family brushes from registered defaults or supplied settings.
 *
 * <p>Type-based creation delegates to BrushRegistry after checking the family. Explicit settings are
 * encoded into a new enabled brush with a fresh id and the common underwater patch distribution.
 * Feature classes own the actual defaults and placement logic.
 */
public final class UnderwaterBrushes {

    public static final Map<String, String> TYPES = BrushRegistry.types(BrushRegistry.Family.UNDERWATER);

    public static Brush create(String type) {

        return BrushRegistry.require(type, BrushRegistry.Family.UNDERWATER).factory().get();
    }

    public static Brush create(String id, String name, UnderwaterSettings settings, double attempts) {

        return new Brush(UUID.randomUUID().toString(), name, id, true,
            new BrushDistribution(attempts, 64, .3), RecipeBook.GSON.toJsonTree(settings).getAsJsonObject());
    }

}
