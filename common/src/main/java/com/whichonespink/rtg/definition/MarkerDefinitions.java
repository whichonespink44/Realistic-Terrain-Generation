package com.whichonespink.rtg.definition;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonObject;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.state.BlockState;

import com.whichonespink.rtg.api.definition.DefinitionKey;
import com.whichonespink.rtg.api.definition.DefinitionValidator;
import com.whichonespink.rtg.api.definition.DefinitionView;
import com.whichonespink.rtg.biome.RtgBiomeSource;

/**
 * Defines and validates the small markers used for azalea, trail ruins and sulfur springs.
 *
 * <p>The definition contains each marker's material, block count, radius and height tolerance. Bounds are
 * independent of the native feature or structure size. Materials must be non-air, fluid-free blocks without
 * block entities, except that trail ruins may use brushable archaeology blocks.
 *
 * <p>WorldDefinitions binds resolved settings to the RTG biome source. Placement code retrieves them through
 * forLevel, which falls back to the built-in defaults for other biome sources.
 */
public final class MarkerDefinitions implements DefinitionValidator {

    public static final DefinitionKey KEY = new DefinitionKey("rtg:markers", "rtg:settings");
    private static final Set<String> KINDS = Set.of("azalea", "trailRuins", "sulfurSprings");
    private static final Set<String> FIELDS = Set.of("block", "minimumBlocks", "maximumBlocks", "radius",
        "heightTolerance");

    public record Marker(BlockState block, int minimumBlocks, int maximumBlocks, int radius, int heightTolerance) {

    }

    public record Settings(Marker azalea, Marker trailRuins, Marker sulfurSprings) {

    }

    public static Settings defaults() {

        return new Settings(new Marker(Blocks.ROOTED_DIRT.defaultBlockState(), 3, 5, 2, 1),
            new Marker(Blocks.SUSPICIOUS_GRAVEL.defaultBlockState(), 1, 1, 0, 0),
            new Marker(Blocks.SULFUR_SPIKE.defaultBlockState(), 1, 1, 0, 0));
    }

    public static Settings forLevel(WorldGenLevel level) {

        var source = level.getLevel().getChunkSource().getGenerator().getBiomeSource();
        if (source instanceof RtgBiomeSource profile) {
            return profile.markers();
        }

        return defaults();
    }

    public static Map<DefinitionKey, JsonObject> documents() {

        var settings = defaults();
        var document = new JsonObject();
        document.add("azalea", json(settings.azalea()));
        document.add("trailRuins", json(settings.trailRuins()));
        document.add("sulfurSprings", json(settings.sulfurSprings()));
        return Map.of(KEY, document);
    }

    private static JsonObject json(Marker marker) {

        var value = new JsonObject();
        value.addProperty("block", BuiltInRegistries.BLOCK.getKey(marker.block().getBlock()).toString());
        value.addProperty("minimumBlocks", marker.minimumBlocks());
        value.addProperty("maximumBlocks", marker.maximumBlocks());
        value.addProperty("radius", marker.radius());
        value.addProperty("heightTolerance", marker.heightTolerance());
        return value;
    }

    public static Settings resolve(DefinitionView view) {

        var document = view.document(KEY);
        if (document == null || !document.keySet().equals(KINDS)) {
            throw new IllegalArgumentException("Marker settings require azalea, trailRuins and sulfurSprings");
        }

        var markers = new TreeMap<String, Marker>();
        for (String kind : KINDS) {
            if (!document.get(kind).isJsonObject()) {
                throw new IllegalArgumentException("Invalid marker " + kind);
            }

            var value = document.getAsJsonObject(kind);
            if (!value.keySet().equals(FIELDS) || !value.get("block").isJsonPrimitive()
                || !value.getAsJsonPrimitive("block").isString()) {
                throw new IllegalArgumentException("Unknown or missing marker field in " + kind);
            }

            var id = Identifier.parse(value.get("block").getAsString());
            var holder = BuiltInRegistries.BLOCK.get(id);
            if (holder.isEmpty()) {
                throw new IllegalArgumentException("Unknown marker block " + id);
            }

            var block = holder.get().value().defaultBlockState();
            boolean archaeology = kind.equals("trailRuins") && block.getBlock() instanceof BrushableBlock;
            if (block.isAir() || !block.getFluidState().isEmpty() || block.hasBlockEntity() && !archaeology) {
                throw new IllegalArgumentException("Unsupported marker material " + id);
            }

            int minimum = integer(value, "minimumBlocks", 1, 9);
            int maximum = integer(value, "maximumBlocks", minimum, 9);
            markers.put(kind, new Marker(block, minimum, maximum, integer(value, "radius", 0, 4),
                integer(value, "heightTolerance", 0, 2)));
        }

        return new Settings(markers.get("azalea"), markers.get("trailRuins"), markers.get("sulfurSprings"));
    }

    private static int integer(JsonObject object, String key, int minimum, int maximum) {

        var value = object.get(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Marker " + key + " must be an integer");
        }

        double number = value.getAsDouble();
        if (!Double.isFinite(number) || number != Math.rint(number) || number < minimum || number > maximum) {
            throw new IllegalArgumentException("Marker " + key + " must be between " + minimum + " and " + maximum);
        }

        return (int) number;
    }

    @Override
    public void validate(DefinitionView view) {

        resolve(view);
    }
}
