package com.whichonespink.rtg.biome.placement.upland;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import com.whichonespink.rtg.biome.placement.definition.PlacementDefinitions;
import com.whichonespink.rtg.biome.placement.definition.PlacementJson;

/**
 * Compiled policy for UplandPlacement's regional votes and GroveContinuity's connected-support test. The grouped
 * records cover woodland fallback, strong mountain support, peak promotion and retention, minority replacement
 * and the grove's minimum connected sample count.
 *
 * <p>Parsing validates field names, numeric ranges and vote counts. Ordinary promotion can't require fewer votes
 * than the strong-support case, and narrow-retention peak and face votes must fit the nine-point vote. Connected
 * grove support is capped at twelve samples.
 *
 * <p>The placement classes own the sampling layouts, evaluation order and caches. This definition supplies
 * thresholds without selecting biomes or querying terrain itself.
 */
public final class UplandContinuityDefinition {

    public record Woodland(int minimumUplandSupport, int minimumWoodlandVotes) {

    }

    public final Woodland woodland;

    public record Strong(double height, double core, double footprint) {

    }

    public final Strong strong;

    public record Promotion(int minimumPeakVotes, int ordinaryPeakVotes, double core, double footprint, double height) {

    }

    public final Promotion promotion;

    public record Participating(int peakVotes, double core, double footprint, double height, double slope,
                                double relief) {

    }

    public final Participating participating;

    public record Narrow(int peakVotes, int faceVotes, double core, double footprint, double height, double slope,
                         double relief) {

    }

    public final Narrow narrow;

    public record Minority(int minimumPeakVotes, int minimumCentreVotes, int minimumWinnerVotes,
                           double maximumCherrySlope, double maximumMeadowSlope) {

    }

    public final Minority minority;

    public record Cherry(int minimumConnectedSamples) {

    }

    public final Cherry cherry;

    private UplandContinuityDefinition(JsonObject root) {

        PlacementJson.fields(root, "version", "id", "woodland", "strong", "promotion", "participating", "narrow", "minority", "cherry");
        number(root, "version", 1, 1);
        PlacementJson.id(root.get("id").getAsString());
        var woodlandData = root.getAsJsonObject("woodland");
        PlacementJson.fields(woodlandData, "minimumUplandSupport", "minimumWoodlandVotes");
        woodland = new Woodland(integer(woodlandData, "minimumUplandSupport", 1, 9), integer(woodlandData, "minimumWoodlandVotes", 1, 9));
        var strongData = root.getAsJsonObject("strong");
        PlacementJson.fields(strongData, "height", "core", "footprint");
        strong = new Strong(number(strongData, "height", 0, 4096), number(strongData, "core", 0, 1), number(strongData, "footprint", 0, 1));
        var promotionData = root.getAsJsonObject("promotion");
        PlacementJson.fields(promotionData, "minimumPeakVotes", "ordinaryPeakVotes", "core", "footprint", "height");
        promotion = new Promotion(integer(promotionData, "minimumPeakVotes", 1, 9), integer(promotionData, "ordinaryPeakVotes", 1, 9), number(promotionData, "core", 0, 1), number(promotionData, "footprint", 0, 1), number(promotionData, "height", 0, 4096));
        var participatingData = root.getAsJsonObject("participating");
        PlacementJson.fields(participatingData, "peakVotes", "core", "footprint", "height", "slope", "relief");
        participating = new Participating(integer(participatingData, "peakVotes", 1, 9), number(participatingData, "core", 0, 1), number(participatingData, "footprint", 0, 1), number(participatingData, "height", 0, 4096), number(participatingData, "slope", 0, 8), number(participatingData, "relief", 0, 4096));
        var narrowData = root.getAsJsonObject("narrow");
        PlacementJson.fields(narrowData, "peakVotes", "faceVotes", "core", "footprint", "height", "slope", "relief");
        narrow = new Narrow(integer(narrowData, "peakVotes", 1, 9), integer(narrowData, "faceVotes", 1, 9), number(narrowData, "core", 0, 1), number(narrowData, "footprint", 0, 1), number(narrowData, "height", 0, 4096), number(narrowData, "slope", 0, 8), number(narrowData, "relief", 0, 4096));
        var minorityData = root.getAsJsonObject("minority");
        PlacementJson.fields(minorityData, "minimumPeakVotes", "minimumCentreVotes", "minimumWinnerVotes", "maximumCherrySlope", "maximumMeadowSlope");
        minority = new Minority(integer(minorityData, "minimumPeakVotes", 1, 9), integer(minorityData, "minimumCentreVotes", 1, 9), integer(minorityData, "minimumWinnerVotes", 1, 9), number(minorityData, "maximumCherrySlope", 0, 8), number(minorityData, "maximumMeadowSlope", 0, 8));
        var cherryData = root.getAsJsonObject("cherry");
        PlacementJson.fields(cherryData, "minimumConnectedSamples");
        cherry = new Cherry(integer(cherryData, "minimumConnectedSamples", 1, 12));
        if (promotion.ordinaryPeakVotes() < promotion.minimumPeakVotes()) {
            throw new IllegalArgumentException("Ordinary promotion requires at least the strong-support vote threshold");
        }

        if (narrow.peakVotes() + narrow.faceVotes() > 9) {
            throw new IllegalArgumentException("Narrow retention exceeds the nine-vote stencil");
        }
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

    public static UplandContinuityDefinition parse(Reader reader) {

        return new UplandContinuityDefinition(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static UplandContinuityDefinition load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, UplandContinuityDefinition.class);
        }

        try (var stream = UplandContinuityDefinition.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing continuity resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid continuity definition " + resource, exception);
        }
    }
}
