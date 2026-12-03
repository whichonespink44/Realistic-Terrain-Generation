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
 * Compiled thresholds for MountainContinuation's face, summit-path and enclosure checks. The grouped records
 * describe eligible face shapes, regional support, upper-face exceptions, allowed path drops and rises, and
 * the summit coverage required around a rocky interior.
 *
 * <p>Parsing rejects unknown fields, invalid IDs and out-of-range or non-finite values. It also prevents the
 * extended path's drop tolerance from being smaller than the nearby tolerance. These checks validate the
 * authored parameters without sampling terrain.
 *
 * <p>Search geometry, traversal order and cache ownership belong to the evaluator and its caller. This definition
 * changes their thresholds, not the size or structure of the summit search.
 */
public final class MountainOwnershipDefinition {

    public record Face(double minimumHeight, double highMeadowHeight, double highMeadowSlope, double meadowSlope,
                       double woodlandSlope, double highMeadowRelief, double softRelief, double ordinarySlope,
                       double ordinaryRelief, double rockyInteriorHeight, double marginalSlope, double marginalRelief) {

    }

    public final Face face;

    public record Support(double height, double strongCore, double strongFootprint, double minimumMountain,
                          double softMountain, double softCore, double softFootprint, double exceptionCore,
                          double exceptionFootprint) {

    }

    public final Support support;

    public record Upper(double height, double slope, double nearbyCrestSlope, double nearbyCrestRelief,
                        double nearbyCrestCore, double nearbyCrestFootprint) {

    }

    public final Upper upper;

    public record Connection(double nearbyDrop, double extendedDrop, double extendedRise, double nearbyCrestRise) {

    }

    public final Connection connection;

    public record Enclosure(int minimumSummits, double sideOffset) {

    }

    public final Enclosure enclosure;

    private MountainOwnershipDefinition(JsonObject root) {

        PlacementJson.fields(root, "version", "id", "face", "support", "upper", "connection", "enclosure");
        if (number(root, "version", 1, 1) != 1) {
            throw new IllegalArgumentException("Unsupported ownership version");
        }

        PlacementJson.id(root.get("id").getAsString());
        var faceData = root.getAsJsonObject("face");
        PlacementJson.fields(faceData, "minimumHeight", "highMeadowHeight", "highMeadowSlope", "meadowSlope", "woodlandSlope", "highMeadowRelief", "softRelief", "ordinarySlope", "ordinaryRelief", "rockyInteriorHeight", "marginalSlope", "marginalRelief");
        face = new Face(number(faceData, "minimumHeight", 0, 4096), number(faceData, "highMeadowHeight", 0, 4096), number(faceData, "highMeadowSlope", 0, 8), number(faceData, "meadowSlope", 0, 8), number(faceData, "woodlandSlope", 0, 8), number(faceData, "highMeadowRelief", 0, 4096), number(faceData, "softRelief", 0, 4096), number(faceData, "ordinarySlope", 0, 8), number(faceData, "ordinaryRelief", 0, 4096), number(faceData, "rockyInteriorHeight", 0, 4096), number(faceData, "marginalSlope", 0, 8), number(faceData, "marginalRelief", 0, 4096));
        var supportData = root.getAsJsonObject("support");
        PlacementJson.fields(supportData, "height", "strongCore", "strongFootprint", "minimumMountain", "softMountain", "softCore", "softFootprint", "exceptionCore", "exceptionFootprint");
        support = new Support(number(supportData, "height", 0, 4096), number(supportData, "strongCore", 0, 1), number(supportData, "strongFootprint", 0, 1), number(supportData, "minimumMountain", 0, 1), number(supportData, "softMountain", 0, 1), number(supportData, "softCore", 0, 1), number(supportData, "softFootprint", 0, 1), number(supportData, "exceptionCore", 0, 1), number(supportData, "exceptionFootprint", 0, 1));
        var upperData = root.getAsJsonObject("upper");
        PlacementJson.fields(upperData, "height", "slope", "nearbyCrestSlope", "nearbyCrestRelief", "nearbyCrestCore", "nearbyCrestFootprint");
        upper = new Upper(number(upperData, "height", 0, 4096), number(upperData, "slope", 0, 8), number(upperData, "nearbyCrestSlope", 0, 8), number(upperData, "nearbyCrestRelief", 0, 4096), number(upperData, "nearbyCrestCore", 0, 1), number(upperData, "nearbyCrestFootprint", 0, 1));
        var connectionData = root.getAsJsonObject("connection");
        PlacementJson.fields(connectionData, "nearbyDrop", "extendedDrop", "extendedRise", "nearbyCrestRise");
        connection = new Connection(number(connectionData, "nearbyDrop", 0, 4096), number(connectionData, "extendedDrop", 0, 4096), number(connectionData, "extendedRise", 0, 4096), number(connectionData, "nearbyCrestRise", 0, 4096));
        var enclosureData = root.getAsJsonObject("enclosure");
        PlacementJson.fields(enclosureData, "minimumSummits", "sideOffset");
        enclosure = new Enclosure(integer(enclosureData, "minimumSummits", 1, 9), number(enclosureData, "sideOffset", 1, 4096));
        if (connection.extendedDrop() < connection.nearbyDrop()) {
            throw new IllegalArgumentException("Extended drop below nearby drop");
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

    public static MountainOwnershipDefinition parse(Reader reader) {

        return new MountainOwnershipDefinition(JsonParser.parseReader(reader).getAsJsonObject());
    }

    public static MountainOwnershipDefinition load(String resource) {

        if (PlacementDefinitions.bundled(resource)) {
            return PlacementDefinitions.get(resource, MountainOwnershipDefinition.class);
        }

        try (var stream = MountainOwnershipDefinition.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing ownership resource " + resource);
            }

            return parse(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Invalid ownership definition " + resource, exception);
        }
    }
}
