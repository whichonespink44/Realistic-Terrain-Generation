package com.whichonespink.rtg.terrain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.gametest.framework.GameTestHelper;

import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Compares terrain expression output with the saved expression baseline.
 *
 * <p>Fixtures cover serialized expressions, evaluated values, masks and numeric boundaries,
 * including signed zero and non-finite inputs. Expected failures are recorded alongside values.
 * The baseline protects these expressions rather than a complete generated landscape.</p>
 */
public final class TerrainExpressionTest {

    @GameTest
    public void preservedExpressions(GameTestHelper test) throws Exception {

        rejectUnknownSignal(test);
        JsonObject actual = snapshot();

        try (var input = TerrainExpressionTest.class.getResourceAsStream("/terrain-expression-baseline.json")) {
            if (input == null) {
                throw new AssertionError("Missing terrain expression baseline");
            }

            JsonObject expected = JsonParser.parseString(new String(input.readAllBytes(),
                StandardCharsets.UTF_8)).getAsJsonObject();
            test.assertTrue(actual.keySet().equals(expected.keySet()), "Expression baseline coverage");
            for (var entry : expected.entrySet()) {
                test.assertTrue(entry.getValue().equals(actual.get(entry.getKey())),
                    "Preserved terrain output: " + entry.getKey());
            }
        }

        test.succeed();
    }

    private static void rejectUnknownSignal(GameTestHelper test) {

        var unknown = TerrainExpression.signal("unknown");
        try {
            unknown.json();
            throw new AssertionError("Unknown signal serialised as a valid resource");
        }
        catch (IllegalStateException expected) {
            test.assertTrue(expected.getMessage().contains("unknown"), "Serialisation identifies the invalid signal");
        }

        try {
            unknown.eval(new TerrainSignals(0, 0, 0, 0, 0, 0, 0));
            throw new AssertionError("Unknown signal evaluated as a valid field");
        }
        catch (IllegalStateException expected) {
            test.assertTrue(expected.getMessage().contains("unknown"), "Evaluation identifies the invalid signal");
        }
    }

    private static JsonObject snapshot() throws Exception {

        Map<String, TerrainExpression> expressions = new LinkedHashMap<>();
        TerrainExpression x = TerrainExpression.signal("e");
        TerrainExpression a = TerrainExpression.constant(-2);
        TerrainExpression b = TerrainExpression.constant(3);
        expressions.put("constant", a);
        expressions.put("negative_zero", TerrainExpression.constant(-0.0));
        for (String id : new String[]{"c", "e", "t", "h", "w", "r", "l"}) {
            expressions.put("signal_" + id, TerrainExpression.signal(id));
        }

        expressions.put("add", TerrainExpression.add(a, x));
        expressions.put("mul", TerrainExpression.mul(b, x));
        expressions.put("min", TerrainExpression.binaryOperation("min", a, x));
        expressions.put("max", TerrainExpression.binaryOperation("max", b, x));
        var zero = TerrainExpression.constant(0);
        expressions.put("smooth_min", TerrainExpression.smin(x, zero, 0.5));
        expressions.put("smooth_max", TerrainExpression.smax(x, zero, 0.5));
        expressions.put("smooth_abs", TerrainExpression.sabs(x, 0.5));
        expressions.put("bounded", new TerrainExpression("bounded", -.25, "0.75", x, null));
        expressions.put("clamp", TerrainExpression.binaryOperation("clamp", x, null));
        expressions.put("smooth", TerrainExpression.smooth(-.25, .75, x));
        expressions.put("abs", TerrainExpression.abs(x));
        expressions.put("inv", TerrainExpression.inv(x));
        expressions.put("blend", TerrainExpression.blend(a, b, TerrainExpression.smooth(-.25, .75, x)));
        expressions.put("nested", TerrainExpression.blend(TerrainExpression.inv(x),
            TerrainExpression.add(a, TerrainExpression.mul(b, x)), x));
        expressions.put("reference", TerrainExpression.ref("rtg:terrain/complete/height"));
        expressions.put("bank_approach", new TerrainExpression("bank_approach", 0, null, x, b));

        double[] values = {-2, -.65, Math.nextDown(-.25), -.25, Math.nextUp(-.25), -0.0, 0.0,
            .05, .4, Math.nextDown(.75), .75, Math.nextUp(.75), 1, 2, Double.NaN,
            Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY};
        JsonObject result = new JsonObject();
        for (var entry : expressions.entrySet()) {
            JsonObject outputs = new JsonObject();
            outputs.addProperty("json", entry.getValue().json().toString());
            JsonArray evaluated = new JsonArray();
            for (double value : values) {
                var signals = new TerrainSignals(.12, value, -.34, .56, -.78, .91, -.11);
                try {
                    evaluated.add(bits(entry.getValue().eval(signals)));
                }
                catch (RuntimeException exception) {
                    evaluated.add(exception.getClass().getName() + ":" + exception.getMessage());
                }
            }

            outputs.add("evaluated", evaluated);
            result.add(entry.getKey(), outputs);
        }

        JsonObject masks = new JsonObject();
        for (int i = -40; i <= 40; i++) {
            double value = i / 40.0;
            var signals = new TerrainSignals(value, -value, value * .7, -value * .6,
                value * .8, value * .2, value * .9);
            JsonObject output = new JsonObject();
            for (var entry : TerrainMasks.masks(signals).entrySet()) {
                output.addProperty(entry.getKey(), bits(entry.getValue()));
            }

            output.addProperty("major", bits(TerrainMasks.majorMountain(signals)));
            output.addProperty("arid", bits(TerrainMasks.aridProvince(signals)));
            output.addProperty("mesa", bits(TerrainMasks.aridMesa(signals)));
            output.addProperty("lake", bits(TerrainMasks.lakeStrength(signals)));
            masks.add(Integer.toString(i), output);
        }

        result.add("masks", masks);
        GenerationSettings complete = GenerationSettings.completePreset();
        var recommended = SimplexTuning.recommended();
        var rugged = SimplexTuning.Family.RUGGED;
        var hillsOnly = SimplexTuning.defaults().with(rugged, rugged.recommended());
        GenerationSettings[] variants = {
            complete,
            complete.withSimplex(recommended),
            complete.withSimplex(hillsOnly),
            complete.withWorld(complete.world().withContinentalBreadth(1.5)
                .withLandBias(.1).withRiverSpread(.5).withClimateBreadth(1.5)),
            complete.withElevation(.12),
            complete.withFactor(1.3),
            complete.withProfile(complete.profile().withScale(.7)),
            complete.withCoast(complete.coast().withOceanFloor(18))
        };
        JsonArray graphs = new JsonArray();
        for (GenerationSettings tuning : variants) {
            JsonObject graph = new JsonObject();
            var functions = TerrainFunctions.build(tuning);

            for (var entry : new TreeMap<>(functions).entrySet()) {
                graph.add(entry.getKey(), entry.getValue());
            }

            graph.add("settings", SurfaceGraphBaseline.restore(TerrainSettingsBuilder.build(tuning), 0));
            graphs.add(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(graph.toString().getBytes(StandardCharsets.UTF_8))));
        }

        result.add("graphs", graphs);
        try {
            new TerrainExpression("smooth", 0, "invalid", x, null);
            throw new AssertionError("Invalid upper bound accepted");
        }
        catch (NumberFormatException expected) {
            result.addProperty("invalid_bound", expected.getClass().getName());
        }

        return result;
    }

    private static String bits(double value) {

        return Long.toHexString(Double.doubleToRawLongBits(value));
    }
}
