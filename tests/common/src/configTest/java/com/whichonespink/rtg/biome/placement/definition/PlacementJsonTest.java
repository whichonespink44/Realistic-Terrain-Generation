package com.whichonespink.rtg.biome.placement.definition;

import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Checks shared placement JSON validation and scalar conversion.
 *
 * <p>Fixtures cover integer bounds, finite values, namespaced IDs and unknown fields. Assertions
 * retain accepted representations, validation order and error messages, including values whose
 * floating-point bit patterns must survive validation unchanged.</p>
 */
public final class PlacementJsonTest {

    public static void run() {

        PlacementJson.fields(new JsonObject(), "required_elsewhere");
        var object = new JsonObject();
        object.addProperty("allowed", 1);
        PlacementJson.fields(object, "allowed");
        object.addProperty("second", 2);
        object.addProperty("first", 3);
        try {
            PlacementJson.fields(object, "allowed");
            throw new AssertionError("Unknown field accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals("Unknown placement field: second"),
                "First unknown field follows document order");
        }

        for (double value : new double[]{0.0, -0.0, Double.MIN_VALUE, -Double.MIN_VALUE,
            Double.MAX_VALUE, -Double.MAX_VALUE}) {
            check(Double.doubleToRawLongBits(PlacementJson.finite(value)) == Double.doubleToRawLongBits(value),
                "Finite values retain their exact bits");
        }

        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            try {
                PlacementJson.finite(value);
                throw new AssertionError("Non-finite value accepted");
            }
            catch (IllegalArgumentException exception) {
                check(exception.getMessage().equals("Non-finite threshold"), "Non-finite error preserved");
            }

            invalidInteger(new JsonPrimitive(value), "Non-finite threshold");
        }

        for (int value : new int[]{Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE}) {
            check(PlacementJson.integer(new JsonPrimitive(value)) == value, "Integer bounds accepted");
            check(PlacementJson.integer(new JsonPrimitive(Integer.toString(value))) == value,
                "Numeric strings retain Gson conversion");
        }

        check(PlacementJson.integer(new JsonPrimitive("1e2")) == 100, "Exponent strings accepted");
        check(PlacementJson.integer(new JsonPrimitive(-0.0)) == 0, "Negative zero converts to zero");
        for (double value : new double[]{Math.nextDown((double) Integer.MIN_VALUE),
            Math.nextUp((double) Integer.MAX_VALUE), -1.5, .5}) {
            invalidInteger(new JsonPrimitive(value), "Expected integer priority");
        }

        for (String id : List.of("minecraft:plains", "test_mod:folder/biome", "a.b-c:_.-/", "0:0")) {
            check(PlacementJson.id(id) == id, "Valid ID is returned unchanged");
        }

        for (String id : List.of("plains", "Minecraft:plains", "test:Upper", ":plains", "test:",
            "test:a:b", "test:with space", "test:back\\slash", " test:biome")) {
            try {
                PlacementJson.id(id);
                throw new AssertionError("Invalid ID accepted: " + id);
            }
            catch (IllegalArgumentException exception) {
                check(exception.getMessage().equals("Expected namespaced ID: " + id), "ID error preserved");
            }
        }

        check(PlacementCandidate.runtimeId("minecraft:plains").equals("plains"), "Vanilla runtime alias unchanged");
        check(PlacementCandidate.runtimeId("test:plains").equals("test:plains"), "Mod namespace retained");
        try {
            PlacementCandidate.of("invalid", "invalid");
            throw new AssertionError("Invalid output accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals("Unknown terrain family invalid"), "Family validated before ID");
        }
    }

    private static void invalidInteger(JsonPrimitive value, String message) {

        try {
            PlacementJson.integer(value);
            throw new AssertionError("Invalid integer accepted");
        }
        catch (IllegalArgumentException exception) {
            check(exception.getMessage().equals(message), "Integer validation order and message retained");
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
