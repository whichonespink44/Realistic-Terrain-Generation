package com.whichonespink.rtg.definition;

import com.google.gson.JsonObject;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import com.whichonespink.rtg.generation.settings.UndergroundRiverSettings;

/**
 * Maps surface edits onto the saved underground river palette without exposing world controls.
 */
final class UndergroundSurfaceDefinitions {

    private static final String[] ROLES = {"base", "firstPatch", "secondPatch"};

    private UndergroundSurfaceDefinitions() {

    }

    static JsonObject document(UndergroundRiverSettings settings) {

        var palette = new JsonObject();
        for (int index = 0; index < ROLES.length; index++) {
            palette.addProperty(ROLES[index], settings.palette().get(index));
        }

        var result = new JsonObject();
        result.add("palette", palette);
        return result;
    }

    static UndergroundRiverSettings resolve(JsonObject surface, UndergroundRiverSettings baseline) {

        var element = surface.remove("undergroundRivers");
        if (element == null) {
            return baseline;
        }

        if (!element.isJsonObject()) {
            throw new IllegalArgumentException("Underground river surfaces must be an object");
        }

        var palette = element.getAsJsonObject().get("palette");
        if (palette == null) {
            return baseline;
        }

        if (!palette.isJsonObject()) {
            throw new IllegalArgumentException("Underground river palette must contain named blocks");
        }

        var result = baseline;
        for (int index = 0; index < ROLES.length; index++) {
            var block = palette.getAsJsonObject().get(ROLES[index]);
            if (block == null) {
                continue;
            }

            if (!block.isJsonPrimitive() || !block.getAsJsonPrimitive().isString() || block.getAsString().isBlank()) {
                throw new IllegalArgumentException("Underground river materials require block IDs");
            }

            String name = block.getAsString();
            if (!name.equals(baseline.palette().get(index))) {
                var id = Identifier.parse(name);
                if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                    throw new IllegalArgumentException("Unknown underground river block: " + name);
                }
            }

            result = result.withBlock(index, name);
        }

        return result;
    }
}
