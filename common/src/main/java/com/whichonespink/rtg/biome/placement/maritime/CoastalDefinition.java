package com.whichonespink.rtg.biome.placement.maritime;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementJson;

/**
 * Defines the height, continentalness and freshwater thresholds used to classify marine beds and potential
 * shores. InitialBiomeSelection uses these gates for initial ownership, while BiomePlacementQueries uses them
 * to identify possible freshwater margins and decide which sites need shoreline probes.
 *
 * <p>Marine eligibility protects configured wetland waterlines before applying the continentalness shortcut.
 * In the overlap with inland terrain, river and wetland influence can reject marine ownership. Shore height
 * alone doesn't establish an ocean connection. ShoreConnection performs that separate bounded check.
 *
 * <p>Parsing validates finite values, ranges and the ordering of coastal heights and continentalness thresholds.
 * These values govern biome classification. They don't set the world's fluid level or inspect water blocks.
 */
public final class CoastalDefinition {

    public final double seaLevel, deepHeight, maximumContinentalness, freshwaterInfluence,
        freshwaterContinentalness, shoreCeiling, steepSlope;
    private final double wetlandWaterlineInset;
    private final double wetlandMarginInfluence;

    private CoastalDefinition(JsonObject root) {

        PlacementJson.fields(root, "version", "id", "seaLevel", "deepHeight", "maximumContinentalness",
            "freshwaterInfluence", "freshwaterContinentalness", "shoreCeiling", "steepSlope",
            "wetlandWaterlineInset", "wetlandMarginInfluence");
        number(root, "version", 1, 1);
        PlacementJson.id(root.get("id").getAsString());
        seaLevel = number(root, "seaLevel", -4096, 4096);
        wetlandWaterlineInset = root.has("wetlandWaterlineInset") ? number(root, "wetlandWaterlineInset", 0, 1) : 0;
        wetlandMarginInfluence = root.has("wetlandMarginInfluence") ? number(root, "wetlandMarginInfluence", 0, 1) : 1;
        deepHeight = number(root, "deepHeight", -4096, 4096);
        maximumContinentalness = number(root, "maximumContinentalness", -2, 2);
        freshwaterInfluence = number(root, "freshwaterInfluence", 0, 1);
        freshwaterContinentalness = number(root, "freshwaterContinentalness", -2, 2);
        shoreCeiling = number(root, "shoreCeiling", -4096, 4096);
        steepSlope = number(root, "steepSlope", 0, 8);
        if (deepHeight >= seaLevel || shoreCeiling <= seaLevel) {
            throw new IllegalArgumentException("Invalid coastal height ordering");
        }

        if (freshwaterContinentalness >= maximumContinentalness) {
            throw new IllegalArgumentException("Invalid marine overlap interval");
        }
    }

    public boolean marineBed(double height, double continentalness, double river, double wetland) {

        if (height >= seaLevel || !mayBeMarine(continentalness)) {
            return false;
        }

        // Protect marsh waterlines before the marine continentalness shortcut.
        if (wetland > wetlandMarginInfluence && height >= seaLevel - wetlandWaterlineInset) {
            return false;
        }

        if (continentalness <= freshwaterContinentalness) {
            return true;
        }

        if (river > freshwaterInfluence || wetland > freshwaterInfluence) {
            return false;
        }

        return true;
    }

    public boolean shallowFreshwaterShelf(double height, double continentalness) {

        return height >= seaLevel - 4 && height < seaLevel && continentalness > freshwaterContinentalness;
    }

    public boolean hasWetlandInfluence(double influence) {

        return influence > wetlandMarginInfluence;
    }

    public boolean mayBeMarine(double continentalness) {

        return continentalness < maximumContinentalness;
    }

    public boolean shoreHeight(double height) {

        return height >= seaLevel && height < shoreCeiling;
    }

    private static double number(JsonObject object, String key, double min, double max) {

        var value = object.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Missing/non-numeric " + key);
        }

        double n = value.getAsDouble();
        if (!Double.isFinite(n) || n < min || n > max) {
            throw new IllegalArgumentException("Out of range " + key);
        }

        return n;
    }

    private static int integer(JsonObject object, String key, int min, int max) {

        double n = number(object, key, min, max);
        if (n != Math.rint(n)) {
            throw new IllegalArgumentException("Fractional " + key);
        }

        return (int) n;
    }

    public static CoastalDefinition parse(Reader reader) {

        return new CoastalDefinition(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static CoastalDefinition load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, CoastalDefinition.class);
        }

        try (var stream = CoastalDefinition.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing coastal resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid coastal definition " + resource, exception);
        }
    }
}
